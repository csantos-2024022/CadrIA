#!/usr/bin/env python3
"""Train and evaluate the first experimental CadrIA openWakeWord model."""

from __future__ import annotations

import hashlib
import argparse
import inspect
import json
import math
import random
import resource
import shutil
import sys
import time
import wave
from collections import defaultdict
from pathlib import Path
from typing import Any

import numpy as np
import onnx
import onnxruntime as ort
import piper_phonemize
import requests
import scipy.io.wavfile
import scipy.signal
import torch
from piper.voice import PiperVoice

from openwakeword.utils import AudioFeatures


ROOT = Path(__file__).resolve().parents[1]
CONFIG_PATH = ROOT / "config" / "train-v0.1.json"
CACHE = ROOT / "cache" / "v0.1"
DATA = ROOT / "data" / "v0.1"
OUTPUT = ROOT / "output"
CHECKPOINTS = ROOT / "checkpoints" / "v0.1"
REPORTS = ROOT / "reports"
OWW_COMMIT = "368c03716d1e92591906a84949bc477f3a834455"
OWW_RELEASE = "https://github.com/dscripka/openWakeWord/releases/download/v0.5.1"


def timer(start: float) -> float:
    return round(time.perf_counter() - start, 3)


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(url: str, destination: Path) -> None:
    if destination.is_file() and destination.stat().st_size > 0:
        return
    destination.parent.mkdir(parents=True, exist_ok=True)
    partial = destination.with_suffix(destination.suffix + ".part")
    print(f"Downloading {destination.name}", flush=True)
    with requests.get(url, stream=True, timeout=180) as response:
        response.raise_for_status()
        with partial.open("wb") as handle:
            for chunk in response.iter_content(1024 * 1024):
                if chunk:
                    handle.write(chunk)
    if not partial.is_file() or partial.stat().st_size == 0:
        raise RuntimeError(f"Empty download: {destination.name}")
    partial.replace(destination)


def read_config(config_path: Path = CONFIG_PATH) -> dict[str, Any]:
    with config_path.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def profile_model_name(profile: dict[str, Any]) -> str:
    return profile.get("model_name", profile["name"])


def prepare_voices(config: dict[str, Any]) -> tuple[dict[str, PiperVoice], list[dict[str, Any]]]:
    base = f"https://huggingface.co/rhasspy/piper-voices/resolve/{config['piper_revision']}"
    voices: dict[str, PiperVoice] = {}
    report = []
    for profile in config["voice_profiles"]:
        model_name = profile_model_name(profile)
        model_path = CACHE / "voices" / f"{model_name}.onnx"
        config_path = CACHE / "voices" / f"{model_name}.onnx.json"
        download(f"{base}/{profile['path']}", model_path)
        download(f"{base}/{profile['path']}.json", config_path)
        if model_name not in voices:
            voices[model_name] = PiperVoice.load(str(model_path), config_path=str(config_path))
        with config_path.open("r", encoding="utf-8") as handle:
            voice_config = json.load(handle)
        espeak_voice = voice_config["espeak"]["voice"]
        phonemes = piper_phonemize.phonemize_espeak(config["target_text"], espeak_voice)[0]
        if not phonemes or "k" not in phonemes or "a" not in phonemes:
            raise RuntimeError(f"Unexpected phonemes for {profile['name']}: {phonemes}")
        sample_path = DATA / "voice_checks" / f"{profile['name']}.wav"
        synthesize(voices[model_name], config["target_text"], sample_path, profile.get("speaker_id"), 1.0, 0.667, 0.8)
        info = normalize_wav(sample_path, config["sample_rate"])
        report.append({**profile, "phonemes": phonemes, "sample": info, "model_sha256": sha256(model_path)})
    return voices, report


def synthesize(
    voice: PiperVoice,
    text: str,
    destination: Path,
    speaker_id: int | None,
    length_scale: float,
    noise_scale: float,
    noise_w: float,
) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    supported = inspect.signature(voice.synthesize).parameters
    candidates: dict[str, Any] = {
        "speaker_id": speaker_id,
        "length_scale": length_scale,
        "noise_scale": noise_scale,
        "noise_w": noise_w,
    }
    kwargs = {key: value for key, value in candidates.items() if key in supported and value is not None}
    with wave.open(str(destination), "wb") as output:
        voice.synthesize(text, output, **kwargs)


def normalize_wav(path: Path, target_rate: int) -> dict[str, Any]:
    sample_rate, audio = scipy.io.wavfile.read(path)
    if audio.size == 0:
        raise RuntimeError(f"Empty WAV: {path}")
    if audio.ndim == 2:
        audio = np.mean(audio.astype(np.float32), axis=1)
    if audio.dtype != np.int16:
        peak = float(np.max(np.abs(audio))) or 1.0
        audio = np.clip(audio.astype(np.float32) / peak * 32767, -32768, 32767).astype(np.int16)
    if sample_rate != target_rate:
        divisor = math.gcd(sample_rate, target_rate)
        # scipy's polyphase filter must receive floating point PCM. Integer PCM
        # can quantize the FIR coefficients and silently produce an all-zero WAV.
        audio = scipy.signal.resample_poly(audio.astype(np.float32), target_rate // divisor, sample_rate // divisor)
        audio = np.clip(audio, -32768, 32767).astype(np.int16)
        scipy.io.wavfile.write(path, target_rate, audio)
    duration = len(audio) / target_rate
    if not 0.15 <= duration <= 5.0:
        raise RuntimeError(f"Invalid duration {duration:.3f}s: {path}")
    peak = int(np.max(np.abs(audio.astype(np.int32))))
    rms = float(np.sqrt(np.mean(audio.astype(np.float64) ** 2)))
    if peak < 32 or rms < 5.0:
        raise RuntimeError(f"Silent or near-silent WAV (peak={peak}, rms={rms:.3f}): {path}")
    return {"rate": target_rate, "channels": 1, "bits": 16, "duration": round(duration, 3), "peak": peak, "rms": round(rms, 3)}


def room_impulse(rng: np.random.Generator, sample_rate: int) -> np.ndarray:
    length = int(rng.uniform(0.035, 0.16) * sample_rate)
    decay = np.exp(-np.linspace(0, rng.uniform(4.0, 8.0), length))
    impulse = rng.normal(0, 1, length) * decay
    impulse[0] += 4.0
    impulse /= np.sum(np.abs(impulse)) + 1e-8
    return impulse.astype(np.float32)


def augment(audio: np.ndarray, rng: np.random.Generator, sample_rate: int, variant: int) -> np.ndarray:
    signal = audio.astype(np.float32)
    if variant > 0 and rng.random() < 0.45:
        # Small resampling changes pitch and speaking rate together. The narrow
        # range adds vocal-tone variation without making the word unintelligible.
        factor = rng.uniform(0.92, 1.08)
        signal = scipy.signal.resample(signal, max(1, int(len(signal) / factor)))
    if variant > 0 and rng.random() < 0.65:
        signal = scipy.signal.fftconvolve(signal, room_impulse(rng, sample_rate), mode="full")[: len(signal)]
    if variant > 0 and rng.random() < 0.55:
        cutoff = rng.uniform(2600, 6500)
        sos = scipy.signal.butter(2, cutoff, btype="lowpass", fs=sample_rate, output="sos")
        signal = scipy.signal.sosfilt(sos, signal)
    gain = rng.uniform(0.28, 1.08) if variant > 0 else rng.uniform(0.72, 1.0)
    signal *= gain
    if variant > 0:
        rms = float(np.sqrt(np.mean(signal ** 2))) + 1e-6
        snr_db = rng.uniform(11, 32)
        noise_rms = rms / (10 ** (snr_db / 20))
        noise = rng.normal(0, noise_rms, len(signal))
        if rng.random() < 0.45:
            noise = scipy.signal.lfilter([1.0], [1.0, -0.94], noise)
            noise *= noise_rms / (float(np.sqrt(np.mean(noise ** 2))) + 1e-6)
        signal += noise
    return np.clip(signal, -32768, 32767).astype(np.int16)


def place_in_clip(audio: np.ndarray, clip_samples: int, rng: np.random.Generator) -> np.ndarray:
    if len(audio) > clip_samples:
        start = (len(audio) - clip_samples) // 2
        return audio[start:start + clip_samples]
    output = np.zeros(clip_samples, dtype=np.int16)
    max_start = clip_samples - len(audio)
    start = int(rng.integers(800, max(801, max_start + 1))) if max_start >= 800 else max_start // 2
    output[start:start + len(audio)] = audio
    return output


def split_for(base_id: str, validation_fraction: float) -> str:
    value = int(hashlib.sha256(base_id.encode()).hexdigest()[:8], 16) / 0xFFFFFFFF
    return "validation" if value < validation_fraction else "train"


def create_dataset(config: dict[str, Any], voices: dict[str, PiperVoice]) -> list[dict[str, Any]]:
    rng = np.random.default_rng(config["seed"])
    manifest: list[dict[str, Any]] = []
    dataset_root = DATA / "dataset"
    if dataset_root.exists():
        resolved_dataset = dataset_root.resolve()
        if resolved_dataset.parent != DATA.resolve() or resolved_dataset.name != "dataset":
            raise RuntimeError(f"Refusing to remove unexpected dataset path: {resolved_dataset}")
        shutil.rmtree(dataset_root)
    for profile_index, profile in enumerate(config["voice_profiles"]):
        voice = voices[profile_model_name(profile)]
        for index in range(config["positive_base_per_profile"]):
            base_id = f"positive-{profile['name']}-{index:04d}"
            split = split_for(base_id, config["validation_fraction"])
            raw_path = DATA / "base" / "positive" / f"{base_id}.wav"
            synthesize(
                voice, config["target_text"], raw_path, profile.get("speaker_id"),
                (0.82, 0.92, 1.0, 1.1, 1.18)[index % 5],
                (0.58, 0.64, 0.70, 0.76)[index % 4],
                (0.72, 0.78, 0.84)[index % 3],
            )
            normalize_wav(raw_path, config["sample_rate"])
            _, raw = scipy.io.wavfile.read(raw_path)
            for variant in range(config["positive_variants_per_base"]):
                clip = place_in_clip(augment(raw, rng, config["sample_rate"], variant), config["clip_samples"], rng)
                path = dataset_root / split / "positive" / f"{base_id}-v{variant}.wav"
                path.parent.mkdir(parents=True, exist_ok=True)
                scipy.io.wavfile.write(path, config["sample_rate"], clip)
                manifest.append({"path": str(path), "label": 1, "split": split, "group": "Cádria", "base_id": base_id})

    profiles = config["voice_profiles"]
    if "negative_phrase_counts" in config:
        negative_jobs = [
            phrase["text"]
            for phrase in config["negative_phrase_counts"]
            for _ in range(phrase["count"])
        ]
        rng.shuffle(negative_jobs)
    else:
        phrases = config["negative_phrases"]
        negative_jobs = [phrases[index % len(phrases)] for index in range(config["negative_speech_base_count"])]
    for index, phrase in enumerate(negative_jobs):
        profile = profiles[index % len(profiles)]
        voice = voices[profile_model_name(profile)]
        base_id = f"negative-{index:04d}"
        split = split_for(base_id, config["validation_fraction"])
        raw_path = DATA / "base" / "negative" / f"{base_id}.wav"
        synthesize(
            voice, phrase, raw_path, profile.get("speaker_id"),
            (0.86, 0.96, 1.06, 1.16)[index % 4], 0.667, 0.8,
        )
        normalize_wav(raw_path, config["sample_rate"])
        _, raw = scipy.io.wavfile.read(raw_path)
        for variant in range(config["negative_variants_per_base"]):
            clip = place_in_clip(augment(raw, rng, config["sample_rate"], variant), config["clip_samples"], rng)
            path = dataset_root / split / "negative" / f"{base_id}-v{variant}.wav"
            path.parent.mkdir(parents=True, exist_ok=True)
            scipy.io.wavfile.write(path, config["sample_rate"], clip)
            manifest.append({"path": str(path), "label": 0, "split": split, "group": phrase, "base_id": base_id})

    for index in range(config["negative_nonspeech_count"]):
        base_id = f"nonspeech-{index:04d}"
        split = split_for(base_id, config["validation_fraction"])
        samples = config["clip_samples"]
        if index % 2 == 0:
            clip = rng.normal(0, rng.uniform(60, 1200), samples)
            group = "ruido sintético"
        else:
            t = np.arange(samples) / config["sample_rate"]
            frequencies = rng.choice([110, 196, 220, 330, 440, 523], size=3, replace=False)
            clip = sum(np.sin(2 * np.pi * frequency * t) for frequency in frequencies)
            clip = clip * rng.uniform(100, 1800)
            group = "tono/música sintética"
        path = dataset_root / split / "negative" / f"{base_id}.wav"
        path.parent.mkdir(parents=True, exist_ok=True)
        scipy.io.wavfile.write(path, config["sample_rate"], np.clip(clip, -32768, 32767).astype(np.int16))
        manifest.append({"path": str(path), "label": 0, "split": split, "group": group, "base_id": base_id})

    manifest_path = DATA / "manifest.json"
    with manifest_path.open("w", encoding="utf-8") as handle:
        json.dump(manifest, handle, ensure_ascii=False, indent=2)
    return manifest


def extract(config: dict[str, Any], manifest: list[dict[str, Any]]) -> tuple[dict[str, np.ndarray], dict[str, list[dict[str, Any]]]]:
    models = CACHE / "features"
    mel = models / "melspectrogram.onnx"
    embedding = models / "embedding_model.onnx"
    download(f"{OWW_RELEASE}/melspectrogram.onnx", mel)
    download(f"{OWW_RELEASE}/embedding_model.onnx", embedding)
    extractor = AudioFeatures(str(mel), str(embedding), inference_framework="onnx", device="cpu", ncpu=2)
    arrays: dict[str, np.ndarray] = {}
    records: dict[str, list[dict[str, Any]]] = {}
    for split in ("train", "validation"):
        selected = [item for item in manifest if item["split"] == split]
        clips = []
        for item in selected:
            rate, audio = scipy.io.wavfile.read(item["path"])
            if rate != config["sample_rate"] or audio.shape != (config["clip_samples"],) or audio.dtype != np.int16:
                raise RuntimeError(f"Dataset WAV contract violation: {item['path']}")
            clips.append(audio)
        feature_array = extractor.embed_clips(np.stack(clips), batch_size=32, ncpu=2).astype(np.float32)
        if feature_array.shape[1:] != (16, 96):
            raise RuntimeError(f"Feature contract violation: {feature_array.shape}")
        np.save(OUTPUT / f"{config['model_name']}_{split}_features.npy", feature_array)
        arrays[split] = feature_array
        records[split] = selected
    return arrays, records


class WakeWordDnn(torch.nn.Module):
    def __init__(self, layer_size: int) -> None:
        super().__init__()
        self.network = torch.nn.Sequential(
            torch.nn.Flatten(), torch.nn.Linear(16 * 96, layer_size),
            torch.nn.LayerNorm(layer_size), torch.nn.ReLU(),
            torch.nn.Linear(layer_size, layer_size), torch.nn.LayerNorm(layer_size),
            torch.nn.ReLU(), torch.nn.Linear(layer_size, 1), torch.nn.Sigmoid(),
        )

    def forward(self, inputs: torch.Tensor) -> torch.Tensor:
        return self.network(inputs)


def predict(model: torch.nn.Module, values: np.ndarray, batch_size: int = 256) -> np.ndarray:
    model.eval()
    outputs = []
    with torch.no_grad():
        for start in range(0, len(values), batch_size):
            outputs.append(model(torch.from_numpy(values[start:start + batch_size])).numpy().reshape(-1))
    return np.concatenate(outputs)


def train(config: dict[str, Any], arrays: dict[str, np.ndarray], records: dict[str, list[dict[str, Any]]]) -> tuple[WakeWordDnn, dict[str, Any]]:
    x_train = arrays["train"]
    y_train = np.array([item["label"] for item in records["train"]], dtype=np.float32)
    x_val = arrays["validation"]
    y_val = np.array([item["label"] for item in records["validation"]], dtype=np.float32)
    positive_indices = np.flatnonzero(y_train == 1)
    negative_indices = np.flatnonzero(y_train == 0)
    rng = np.random.default_rng(config["seed"])
    model = WakeWordDnn(config["layer_size"])
    optimizer = torch.optim.Adam(model.parameters(), lr=config["learning_rate"])
    criterion = torch.nn.BCELoss()
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=config["max_steps"], eta_min=config["learning_rate"] / 20)
    best_loss = float("inf")
    best_step = 0
    stale = 0
    initial_loss = None
    final_loss = None
    checkpoint = CHECKPOINTS / f"{config['model_name']}_best.pt"
    half = config["batch_size"] // 2

    for step in range(1, config["max_steps"] + 1):
        indices = np.concatenate((rng.choice(positive_indices, half), rng.choice(negative_indices, config["batch_size"] - half)))
        rng.shuffle(indices)
        inputs = torch.from_numpy(x_train[indices])
        labels = torch.from_numpy(y_train[indices]).unsqueeze(1)
        model.train()
        optimizer.zero_grad()
        loss = criterion(model(inputs), labels)
        if not torch.isfinite(loss):
            raise RuntimeError("Non-finite training loss")
        loss.backward()
        optimizer.step()
        scheduler.step()
        if initial_loss is None:
            initial_loss = float(loss.detach())
        final_loss = float(loss.detach())

        if step % config["evaluation_interval"] == 0:
            val_scores = predict(model, x_val)
            clipped = np.clip(val_scores, 1e-7, 1 - 1e-7)
            val_loss = float(-np.mean(y_val * np.log(clipped) + (1 - y_val) * np.log(1 - clipped)))
            print(f"step={step} train_loss={final_loss:.6f} val_loss={val_loss:.6f}", flush=True)
            if val_loss < best_loss - 1e-5:
                best_loss, best_step, stale = val_loss, step, 0
                torch.save(model.state_dict(), checkpoint)
            else:
                stale += 1
            if step >= config["minimum_steps"] and stale >= config["early_stopping_patience"]:
                break
    model.load_state_dict(torch.load(checkpoint, map_location="cpu", weights_only=True))
    return model, {
        "steps_completed": step, "best_step": best_step, "batch_size": config["batch_size"],
        "optimizer": "Adam", "learning_rate": config["learning_rate"],
        "scheduler": "CosineAnnealingLR", "initial_loss": initial_loss,
        "final_training_loss": final_loss, "best_validation_loss": best_loss,
        "checkpoint": str(checkpoint.relative_to(ROOT)),
    }


def distribution(scores: np.ndarray) -> dict[str, float]:
    return {name: round(float(value), 6) for name, value in {
        "min": np.min(scores), "p05": np.quantile(scores, 0.05), "p25": np.quantile(scores, 0.25),
        "median": np.median(scores), "mean": np.mean(scores), "p75": np.quantile(scores, 0.75),
        "p95": np.quantile(scores, 0.95), "max": np.max(scores),
    }.items()}


def evaluate_scores(scores: np.ndarray, config: dict[str, Any], records: list[dict[str, Any]]) -> dict[str, Any]:
    labels = np.array([item["label"] for item in records])
    metrics = []
    for threshold in config["thresholds"]:
        predictions = scores >= threshold
        tp = int(np.sum(predictions & (labels == 1)))
        fn = int(np.sum(~predictions & (labels == 1)))
        fp = int(np.sum(predictions & (labels == 0)))
        tn = int(np.sum(~predictions & (labels == 0)))
        metrics.append({
            "threshold": threshold, "tp": tp, "fn": fn, "fp": fp, "tn": tn,
            "recall": round(tp / max(1, tp + fn), 6),
            "false_reject_rate": round(fn / max(1, tp + fn), 6),
            "false_positive_rate": round(fp / max(1, fp + tn), 6),
            "precision": round(tp / max(1, tp + fp), 6),
        })
    grouped: dict[str, list[float]] = defaultdict(list)
    for item, score in zip(records, scores):
        if item["label"] == 0:
            grouped[item["group"]].append(float(score))
    confusers = sorted(
        ({"phrase": key, "max": max(values), "mean": sum(values) / len(values), "count": len(values)} for key, values in grouped.items()),
        key=lambda item: item["max"], reverse=True,
    )[:15]
    return {
        "count": len(scores), "positive_count": int(np.sum(labels == 1)), "negative_count": int(np.sum(labels == 0)),
        "threshold_metrics": metrics, "positive_scores": distribution(scores[labels == 1]),
        "negative_scores": distribution(scores[labels == 0]), "highest_scoring_negative_groups": confusers,
        "scores": scores,
    }


def evaluate(model: WakeWordDnn, config: dict[str, Any], features: np.ndarray, records: list[dict[str, Any]]) -> dict[str, Any]:
    return evaluate_scores(predict(model, features), config, records)


def evaluate_onnx(path: Path, config: dict[str, Any], features: np.ndarray, records: list[dict[str, Any]]) -> dict[str, Any]:
    if not path.is_file():
        raise RuntimeError(f"Baseline ONNX is missing: {path}")
    session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    input_name = session.get_inputs()[0].name
    scores = np.array([
        session.run(None, {input_name: row[None].astype(np.float32)})[0][0, 0]
        for row in features
    ])
    return evaluate_scores(scores, config, records)


def export_and_validate(model: WakeWordDnn, config: dict[str, Any], validation_features: np.ndarray) -> dict[str, Any]:
    path = OUTPUT / f"{config['model_name']}.onnx"
    model.eval()
    torch.onnx.export(model, torch.zeros((1, 16, 96), dtype=torch.float32), path, input_names=["input"], output_names=["score"], opset_version=config["onnx_opset"])
    graph = onnx.load(path)
    onnx.checker.check_model(graph)
    session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    input_info, output_info = session.get_inputs()[0], session.get_outputs()[0]
    sample = validation_features[: min(64, len(validation_features))]
    pytorch_scores = predict(model, sample)
    onnx_scores = np.array([session.run(None, {input_info.name: row[None].astype(np.float32)})[0][0, 0] for row in sample])
    if input_info.type != "tensor(float)" or input_info.shape != [1, 16, 96]:
        raise RuntimeError(f"Invalid ONNX input: {input_info.type} {input_info.shape}")
    if output_info.type != "tensor(float)" or output_info.shape != [1, 1]:
        raise RuntimeError(f"Invalid ONNX output: {output_info.type} {output_info.shape}")
    if not np.isfinite(onnx_scores).all() or np.any((onnx_scores < 0) | (onnx_scores > 1)):
        raise RuntimeError("ONNX produced invalid probabilities")
    return {
        "path": str(path.relative_to(ROOT)), "size_bytes": path.stat().st_size, "sha256": sha256(path),
        "opset": graph.opset_import[0].version,
        "input": {"name": input_info.name, "type": input_info.type, "shape": input_info.shape},
        "output": {"name": output_info.name, "type": output_info.type, "shape": output_info.shape},
        "onnxruntime": True, "finite_probability": True,
        "parity_samples": len(sample), "max_abs_pytorch_onnx_difference": float(np.max(np.abs(pytorch_scores - onnx_scores))),
    }


def directory_size(path: Path) -> int:
    return sum(item.stat().st_size for item in path.rglob("*") if item.is_file())


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", default=str(CONFIG_PATH))
    args = parser.parse_args()
    config_path = Path(args.config)
    if not config_path.is_absolute():
        config_path = ROOT / config_path
    config = read_config(config_path)
    global CACHE, DATA, CHECKPOINTS
    workspace_version = config["workspace_version"]
    CACHE = ROOT / "cache" / workspace_version
    DATA = ROOT / "data" / workspace_version
    CHECKPOINTS = ROOT / "checkpoints" / workspace_version
    random.seed(config["seed"])
    np.random.seed(config["seed"])
    torch.manual_seed(config["seed"])
    for directory in (CACHE, DATA, OUTPUT, CHECKPOINTS, REPORTS):
        directory.mkdir(parents=True, exist_ok=True)
    summary: dict[str, Any] = {"success": False, "openwakeword_commit": OWW_COMMIT, "config": config, "timings_seconds": {}}
    overall = time.perf_counter()
    try:
        stage = time.perf_counter()
        voices, voice_report = prepare_voices(config)
        manifest = create_dataset(config, voices)
        summary["timings_seconds"]["voice_download_generation_augmentation"] = timer(stage)
        summary["voices"] = voice_report
        summary["dataset"] = {
            "total": len(manifest),
            "positive": sum(item["label"] == 1 for item in manifest),
            "negative": sum(item["label"] == 0 for item in manifest),
            "train": sum(item["split"] == "train" for item in manifest),
            "validation": sum(item["split"] == "validation" for item in manifest),
            "augmentations": ["speed/Piper length scale", "resampling pitch/rate ±8%", "gain", "temporal placement/silence", "additive noise/SNR 11-32 dB", "synthetic room impulse/reverberation", "low-pass/distance simulation"],
        }

        stage = time.perf_counter()
        arrays, records = extract(config, manifest)
        summary["timings_seconds"]["official_feature_extraction"] = timer(stage)
        summary["features"] = {key: list(value.shape) for key, value in arrays.items()}

        stage = time.perf_counter()
        model, training = train(config, arrays, records)
        summary["timings_seconds"]["training"] = timer(stage)
        summary["training"] = training

        stage = time.perf_counter()
        evaluation = evaluate(model, config, arrays["validation"], records["validation"])
        scores = evaluation.pop("scores")
        summary["evaluation"] = evaluation
        baseline_name = config.get("baseline_model")
        if baseline_name:
            baseline = evaluate_onnx(OUTPUT / baseline_name, config, arrays["validation"], records["validation"])
            baseline.pop("scores")
            summary["comparison_on_v0.2_validation"] = {
                "baseline_model": baseline_name,
                "baseline": baseline,
                "candidate_model": f"{config['model_name']}.onnx",
                "candidate": evaluation,
            }
        summary["onnx"] = export_and_validate(model, config, arrays["validation"])
        summary["timings_seconds"]["evaluation_and_onnx"] = timer(stage)
        np.save(OUTPUT / f"{config['model_name']}_validation_scores.npy", scores)
        summary["success"] = True
    finally:
        summary["timings_seconds"]["total"] = timer(overall)
        summary["peak_rss_kib"] = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
        summary["disk_bytes"] = {"cache": directory_size(CACHE), "dataset": directory_size(DATA), "output": directory_size(OUTPUT), "checkpoints": directory_size(CHECKPOINTS)}
        report = REPORTS / f"{config['model_name']}-summary.json"
        with report.open("w", encoding="utf-8") as handle:
            json.dump(summary, handle, ensure_ascii=False, indent=2)
        print(f"\n=== {config['model_name'].upper()} SUMMARY ===")
        print(json.dumps(summary, ensure_ascii=False, indent=2))
        print(f"Report: {report}")
    return 0 if summary["success"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
