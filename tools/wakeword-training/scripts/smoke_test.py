#!/usr/bin/env python3
"""Minimal, reproducible openWakeWord training smoke test for CadrIA.

Generated audio, features, checkpoints, reports, and ONNX files stay in ignored
directories. This script never reads or writes Android production assets.
"""

from __future__ import annotations

import hashlib
import inspect
import json
import random
import resource
import sys
import time
import wave
from pathlib import Path
from typing import Any

import numpy as np
import onnx
import onnxruntime as ort
import requests
import scipy.io.wavfile
import scipy.signal
import torch
from piper.voice import PiperVoice

from openwakeword.utils import AudioFeatures


ROOT = Path(__file__).resolve().parents[1]
CONFIG_PATH = ROOT / "config" / "smoke-test.json"
CACHE_DIR = ROOT / "cache"
DATA_DIR = ROOT / "data"
OUTPUT_DIR = ROOT / "output"
CHECKPOINT_DIR = ROOT / "checkpoints"
REPORT_DIR = ROOT / "reports"
OWW_COMMIT = "368c03716d1e92591906a84949bc477f3a834455"
OWW_RELEASE_BASE = "https://github.com/dscripka/openWakeWord/releases/download/v0.5.1"


def elapsed(start: float) -> float:
    return round(time.perf_counter() - start, 3)


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(url: str, destination: Path, expected_sha256: str) -> None:
    if destination.is_file() and destination.stat().st_size > 0:
        if sha256(destination) != expected_sha256:
            raise RuntimeError(f"Checksum mismatch for cached file: {destination.name}")
        return
    destination.parent.mkdir(parents=True, exist_ok=True)
    temporary = destination.with_suffix(destination.suffix + ".part")
    print(f"Downloading {destination.name} ...", flush=True)
    with requests.get(url, stream=True, timeout=120) as response:
        response.raise_for_status()
        with temporary.open("wb") as handle:
            for chunk in response.iter_content(chunk_size=1024 * 1024):
                if chunk:
                    handle.write(chunk)
    if temporary.stat().st_size == 0:
        raise RuntimeError(f"Downloaded an empty file: {destination.name}")
    if sha256(temporary) != expected_sha256:
        raise RuntimeError(f"Checksum mismatch for downloaded file: {destination.name}")
    temporary.replace(destination)


def load_config() -> dict[str, Any]:
    with CONFIG_PATH.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def synthesize_one(
    voice: PiperVoice,
    text: str,
    destination: Path,
    sample_index: int,
) -> None:
    # Piper 1.2 exposes these optional controls. Introspection keeps this pinned
    # invocation explicit if a wheel differs between supported platforms.
    parameters = inspect.signature(voice.synthesize).parameters
    candidate_kwargs: dict[str, float] = {
        "length_scale": (0.88, 1.0, 1.12)[sample_index % 3],
        "noise_scale": (0.62, 0.667, 0.72)[sample_index % 3],
        "noise_w": (0.75, 0.8, 0.85)[sample_index % 3],
    }
    kwargs = {key: value for key, value in candidate_kwargs.items() if key in parameters}
    destination.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(destination), "wb") as wav_file:
        voice.synthesize(text, wav_file, **kwargs)


def normalize_wav(path: Path, target_rate: int) -> dict[str, Any]:
    source_rate, audio = scipy.io.wavfile.read(path)
    if audio.size == 0:
        raise RuntimeError(f"Piper produced an empty WAV: {path.name}")
    if audio.ndim == 2:
        audio = np.mean(audio.astype(np.float32), axis=1)
    if audio.dtype != np.int16:
        peak = float(np.max(np.abs(audio))) or 1.0
        audio = np.clip(audio.astype(np.float32) / peak * 32767.0, -32768, 32767).astype(np.int16)
    if source_rate != target_rate:
        divisor = np.gcd(source_rate, target_rate)
        audio = scipy.signal.resample_poly(audio, target_rate // divisor, source_rate // divisor)
        audio = np.clip(audio, -32768, 32767).astype(np.int16)
        scipy.io.wavfile.write(path, target_rate, audio)
    duration = len(audio) / target_rate
    if not 0.15 <= duration <= 5.0:
        raise RuntimeError(f"Unexpected WAV duration ({duration:.3f}s): {path.name}")
    return {
        "sample_rate": target_rate,
        "channels": 1,
        "sample_width_bits": 16,
        "duration_seconds": round(duration, 3),
        "samples": int(len(audio)),
    }


def generate_audio(config: dict[str, Any]) -> dict[str, Any]:
    model_path = CACHE_DIR / f"{config['piper_voice']}.onnx"
    model_config_path = CACHE_DIR / f"{config['piper_voice']}.onnx.json"
    download(config["piper_model_url"], model_path, config["piper_model_sha256"])
    download(config["piper_config_url"], model_config_path, config["piper_config_sha256"])
    voice = PiperVoice.load(str(model_path), config_path=str(model_config_path))

    positive_count = config["positive_train_count"] + config["positive_validation_count"]
    jobs: list[tuple[str, str, Path]] = []
    for index in range(positive_count):
        split = "train" if index < config["positive_train_count"] else "validation"
        jobs.append((config["positive_text"], f"positive/{split}", DATA_DIR / "positive" / split / f"positive_{index:03d}.wav"))
    negatives = config["negative_phrases"] * config["negative_repetitions"]
    for index, phrase in enumerate(negatives):
        split = "train" if index < int(len(negatives) * 0.75) else "validation"
        jobs.append((phrase, f"negative/{split}", DATA_DIR / "negative" / split / f"negative_{index:03d}.wav"))

    metadata = []
    for index, (text, label, path) in enumerate(jobs):
        if not path.is_file() or path.stat().st_size == 0:
            synthesize_one(voice, text, path, index)
        wav_info = normalize_wav(path, config["sample_rate"])
        metadata.append({"file": str(path.relative_to(ROOT)), "label": label, **wav_info})
    return {
        "positive_count": positive_count,
        "negative_count": len(negatives),
        "files": metadata,
        "voice_model_sha256": sha256(model_path),
    }


def load_fixed_clips(paths: list[Path], clip_samples: int) -> np.ndarray:
    clips = []
    for path in paths:
        sample_rate, audio = scipy.io.wavfile.read(path)
        if sample_rate != 16000 or audio.ndim != 1 or audio.dtype != np.int16:
            raise RuntimeError(f"WAV contract violation after normalization: {path}")
        if len(audio) > clip_samples:
            start = (len(audio) - clip_samples) // 2
            audio = audio[start:start + clip_samples]
        else:
            left = (clip_samples - len(audio)) // 2
            audio = np.pad(audio, (left, clip_samples - len(audio) - left))
        clips.append(audio)
    return np.stack(clips).astype(np.int16)


def extract_features(config: dict[str, Any]) -> dict[str, np.ndarray]:
    model_dir = CACHE_DIR / "openwakeword-features"
    mel_path = model_dir / "melspectrogram.onnx"
    embedding_path = model_dir / "embedding_model.onnx"
    download(f"{OWW_RELEASE_BASE}/melspectrogram.onnx", mel_path, config["melspectrogram_sha256"])
    download(f"{OWW_RELEASE_BASE}/embedding_model.onnx", embedding_path, config["embedding_model_sha256"])
    extractor = AudioFeatures(
        melspec_model_path=str(mel_path),
        embedding_model_path=str(embedding_path),
        inference_framework="onnx",
        device="cpu",
        ncpu=2,
    )

    result: dict[str, np.ndarray] = {}
    for label in ("positive", "negative"):
        for split in ("train", "validation"):
            key = f"{label}_{split}"
            paths = sorted((DATA_DIR / label / split).glob("*.wav"))
            clips = load_fixed_clips(paths, config["clip_samples"])
            features = extractor.embed_clips(clips, batch_size=min(8, len(clips)), ncpu=2).astype(np.float32)
            if features.shape[1:] != (16, 96):
                raise RuntimeError(f"Official feature shape for {key} is {features.shape}, expected [N,16,96]")
            np.save(OUTPUT_DIR / f"{key}_features.npy", features)
            result[key] = features
    return result


class WakeWordDnn(torch.nn.Module):
    """The minimal DNN classifier structure used by openWakeWord Model."""

    def __init__(self, layer_size: int) -> None:
        super().__init__()
        self.network = torch.nn.Sequential(
            torch.nn.Flatten(),
            torch.nn.Linear(16 * 96, layer_size),
            torch.nn.LayerNorm(layer_size),
            torch.nn.ReLU(),
            torch.nn.Linear(layer_size, layer_size),
            torch.nn.LayerNorm(layer_size),
            torch.nn.ReLU(),
            torch.nn.Linear(layer_size, 1),
            torch.nn.Sigmoid(),
        )

    def forward(self, inputs: torch.Tensor) -> torch.Tensor:
        return self.network(inputs)


def train_and_export(features: dict[str, np.ndarray], config: dict[str, Any]) -> dict[str, Any]:
    x_train = np.concatenate((features["positive_train"], features["negative_train"]))
    y_train = np.concatenate((np.ones(len(features["positive_train"])), np.zeros(len(features["negative_train"]))))
    generator = np.random.default_rng(config["seed"])
    model = WakeWordDnn(config["layer_size"])
    optimizer = torch.optim.Adam(model.parameters(), lr=config["learning_rate"])
    criterion = torch.nn.BCELoss()
    losses: list[float] = []

    model.train()
    for _ in range(config["training_steps"]):
        indices = generator.integers(0, len(x_train), size=config["batch_size"])
        inputs = torch.from_numpy(x_train[indices])
        labels = torch.from_numpy(y_train[indices].astype(np.float32)).unsqueeze(1)
        optimizer.zero_grad()
        predictions = model(inputs)
        loss = criterion(predictions, labels)
        if not torch.isfinite(loss):
            raise RuntimeError("Training loss became non-finite")
        loss.backward()
        optimizer.step()
        losses.append(float(loss.detach()))

    checkpoint_path = CHECKPOINT_DIR / "cadria_smoke.pt"
    torch.save(model.state_dict(), checkpoint_path)
    onnx_path = OUTPUT_DIR / "cadria_smoke.onnx"
    model.eval()
    torch.onnx.export(
        model,
        torch.zeros((1, 16, 96), dtype=torch.float32),
        onnx_path,
        input_names=["input"],
        output_names=["score"],
        opset_version=config["onnx_opset"],
    )
    return {
        "model": model,
        "onnx_path": onnx_path,
        "initial_loss": round(losses[0], 6),
        "final_loss": round(losses[-1], 6),
        "optimizer_steps": len(losses),
        "checkpoint": str(checkpoint_path.relative_to(ROOT)),
    }


def validate_onnx(path: Path) -> dict[str, Any]:
    model = onnx.load(path)
    onnx.checker.check_model(model)
    session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    model_input = session.get_inputs()[0]
    model_output = session.get_outputs()[0]
    result = session.run(None, {model_input.name: np.zeros((1, 16, 96), dtype=np.float32)})[0]
    score = float(result[0, 0])
    if model_input.type != "tensor(float)" or model_input.shape != [1, 16, 96]:
        raise RuntimeError(f"Unexpected ONNX input contract: {model_input.type} {model_input.shape}")
    if model_output.type != "tensor(float)" or model_output.shape != [1, 1]:
        raise RuntimeError(f"Unexpected ONNX output contract: {model_output.type} {model_output.shape}")
    if not np.isfinite(result).all() or not 0.0 <= score <= 1.0:
        raise RuntimeError(f"ONNX output is not a finite probability: {result}")
    return {
        "valid": True,
        "opset": model.opset_import[0].version,
        "input": {"name": model_input.name, "type": model_input.type, "shape": model_input.shape},
        "output": {"name": model_output.name, "type": model_output.type, "shape": model_output.shape},
        "zero_input_score": score,
        "onnxruntime_execution": True,
        "size_bytes": path.stat().st_size,
        "sha256": sha256(path),
    }


def directory_size(path: Path) -> int:
    return sum(item.stat().st_size for item in path.rglob("*") if item.is_file())


def main() -> int:
    config = load_config()
    random.seed(config["seed"])
    np.random.seed(config["seed"])
    torch.manual_seed(config["seed"])
    for directory in (CACHE_DIR, DATA_DIR, OUTPUT_DIR, CHECKPOINT_DIR, REPORT_DIR):
        directory.mkdir(parents=True, exist_ok=True)

    summary: dict[str, Any] = {
        "success": False,
        "openwakeword_commit": OWW_COMMIT,
        "python": sys.version.split()[0],
        "versions": {
            "numpy": np.__version__,
            "onnx": onnx.__version__,
            "onnxruntime": ort.__version__,
            "torch": torch.__version__,
        },
        "piper_voice": config["piper_voice"],
        "positive_text": config["positive_text"],
        "timings_seconds": {},
    }
    overall_start = time.perf_counter()
    try:
        stage = time.perf_counter()
        audio_summary = generate_audio(config)
        summary["timings_seconds"]["synthetic_generation_and_wav_validation"] = elapsed(stage)
        summary["audio"] = audio_summary

        stage = time.perf_counter()
        features = extract_features(config)
        summary["timings_seconds"]["official_feature_extraction"] = elapsed(stage)
        summary["features"] = {key: list(value.shape) for key, value in features.items()}

        stage = time.perf_counter()
        training = train_and_export(features, config)
        summary["timings_seconds"]["training_and_export"] = elapsed(stage)
        summary["training"] = {key: value for key, value in training.items() if key not in ("model", "onnx_path")}

        stage = time.perf_counter()
        summary["onnx"] = validate_onnx(training["onnx_path"])
        summary["timings_seconds"]["onnx_validation"] = elapsed(stage)
        summary["success"] = True
    finally:
        summary["timings_seconds"]["total"] = elapsed(overall_start)
        summary["peak_rss_kib"] = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
        summary["disk_bytes"] = {
            "cache": directory_size(CACHE_DIR),
            "data": directory_size(DATA_DIR),
            "output": directory_size(OUTPUT_DIR),
            "checkpoints": directory_size(CHECKPOINT_DIR),
        }
        report_path = REPORT_DIR / "smoke-test-summary.json"
        with report_path.open("w", encoding="utf-8") as handle:
            json.dump(summary, handle, indent=2, ensure_ascii=False)
        print("\n=== CADRIA WAKE WORD SMOKE TEST SUMMARY ===")
        print(json.dumps(summary, indent=2, ensure_ascii=False))
        print(f"Summary: {report_path}")
    return 0 if summary["success"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
