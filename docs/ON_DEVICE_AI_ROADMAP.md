# On-device AI roadmap (no VPS)

Ghost DSLR Studio will use on-device inference. A VPS or hosted AI API is not required.

## Data flow

1. The user chooses Photo 1 and Photo 2 in Android's photo picker.
2. The app downloads an approved model package from a model release URL only when the user chooses to install/update it.
3. The model package is stored in app-private storage and verified with a pinned SHA-256 checksum.
4. Photo pixels and edit prompts are processed locally on the phone.
5. The edited result is previewed and saved only when the user taps Save.

The photo and prompt must never be uploaded to a cloud inference endpoint. Model download traffic is separate from private photo editing. Do not add analytics or crash logs that include photos, prompts, filenames, or personal metadata.

## Device target and constraints

Primary target: OnePlus 13R, Android 17. The app must query available RAM, storage, supported acceleration and thermal state at runtime; do not assume every device can run every model. Start with a small segmentation/portrait model and image enhancement pipeline. Full generative pose/body/background transfer is a much larger task and must not be represented as working until a real model is integrated and tested on the target phone.

## Implementation phases

1. Model manager: model download over HTTPS, checksum verification, progress, pause/retry, storage estimate, delete model.
2. On-device runtime: evaluate Android-compatible ONNX Runtime or LiteRT support for the chosen model; benchmark CPU/GPU/NPU execution on the target phone.
3. First real feature: local portrait segmentation/background masking with edge refinement.
4. Local image enhancement and preview pipeline.
5. Generative image editing / reference transfer only after selecting a model that fits device memory and license requirements.
6. Privacy verification: test with network monitoring and confirm that photo/prompt data never leaves the device during inference.

## Current status

The existing app still contains the manual photo adjustment editor and two-photo selection UI. The on-device AI model and inference pipeline are NOT implemented yet. The AI Generate and Reference Transfer controls must continue to state this honestly until end-to-end device tests pass.

## Model licensing and costs

Use only models whose license permits the intended app distribution. No paid inference API or VPS is part of this architecture. Model downloads may use internet data; users should be told the download size before installing a model. Device compute, battery, heat, memory and free storage are practical limits, so "unlimited" performance cannot be promised.
