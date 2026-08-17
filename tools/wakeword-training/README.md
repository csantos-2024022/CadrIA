# CadrIA custom wake word training smoke test

This directory contains the isolated, CPU-only and reproducible training
pipeline for CadrIA's custom wake word. Generated models are not copied into
Android automatically.

## Run

Requirements: Docker Desktop running with Linux containers and about 3 GB of
memory available to the container.

```powershell
.\tools\wakeword-training\smoke-test.ps1
```

Use `-Rebuild` only when the Dockerfile or dependency lock changes. Generated
audio, features, reports, checkpoints, caches, and `cadria_smoke.onnx` are kept
locally in ignored directories.

## Reproducibility decisions

- Base image: Python 3.10.16 slim Bookworm, pinned by digest.
- openWakeWord: commit `368c03716d1e92591906a84949bc477f3a834455`
  (2025-12-30), version 0.6.0. This revision retains the `[16,96]` classifier
  contract and exports ONNX at opset 13 while making TFLite conversion optional.
- Piper: `piper-tts==1.2.0`, voice `es_ES-carlfm-x_low`.
- Pronunciation used by the smoke test: `Cádria`.
- Random seed: `20260817`.

The official `AudioFeatures` ONNX pipeline is used for the melspectrogram and
Google speech embedding backbone. The small classifier follows openWakeWord's
documented DNN structure and is trained for only 30 optimizer steps. Its output
is a technical artifact, not a usable wake-word model.

## Controlled workaround

The upstream all-in-one training CLI imports its complete augmentation and
legacy conversion stack even when only a small subset is requested. At this
revision that includes a `tensorflow-cpu==2.8.1` pin, which has no supported
Python 3.10 wheel, as well as large production datasets and the external
`piper-sample-generator` API. The smoke test therefore calls the official
feature extractor directly, uses Piper's pinned Python API, and performs the
minimal PyTorch classifier loop/export locally. No upstream source is patched.

This workaround must be revisited before full-scale Phase 3 training. In
particular, production training still needs large real negative feature sets,
augmentation/RIR data, robust validation, and a reproducible Piper voice mix.

## Experimental CadrIA v0.1

After the smoke test succeeds, the first multi-voice experimental model can be
trained with:

```powershell
.\tools\wakeword-training\train-cadria.ps1
```

This CPU pipeline creates a reproducible synthetic train/validation split,
controlled acoustic augmentations, threshold metrics, PyTorch/ONNX parity
checks, and `output/cadria_v0.1.onnx`. All datasets and generated artifacts
remain ignored. The model is not copied into Android automatically.

For the hard-negative-focused v0.2 experiment, keep `cadria_v0.1.onnx` in the
ignored output directory and run:

```powershell
.\tools\wakeword-training\train-cadria-v0.2.ps1
```

The resulting report evaluates both versions on the exact same v0.2 validation
features. This comparison is synthetic and does not replace physical scoring.

## Approved production model

`cadria_v0.2.onnx` is the model currently approved for Android production. It
was validated physically on the target Honor device before replacing the former
Hey Jarvis wake word. Production uses threshold `0.50`.

For a future v0.3, add a versioned configuration and launcher based on the v0.2
files. Keep generated audio, datasets, features, reports, caches, checkpoints,
and candidate ONNX files in their existing ignored directories until a model
has completed synthetic and physical validation.
