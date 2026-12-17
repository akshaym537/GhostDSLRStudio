# Ghost AI Super Zoom roadmap

## Product decision

Build a genuinely on-device photo super-resolution feature for Ghost DSLR Studio. User photos must remain on the phone during inference. No VPS, hosted inference API, or recurring AI subscription is part of this plan.

Primary test device: OnePlus 13R (ARM64, Android 17 as reported by the project owner). Runtime capability, available memory, storage and thermal state must still be checked on-device.

## Phase 1 — integrate a pretrained model

### Selected first model

Evaluate the general-photo **Real-ESRGAN x4plus** model, not the anime model. The upstream project provides pretrained image-restoration models, training code, tiling support and a BSD-3-Clause repository license. Review model-weight and conversion terms separately before redistributing any weights.

### Android runtime

Use **Tencent ncnn** as the leading Android runtime candidate because Real-ESRGAN has an ncnn implementation and Android projects demonstrate ARM Android packaging. Before app integration, pin a known ncnn release, ABI, native libraries, model conversion and checksums. Do not assume a desktop Vulkan executable is directly usable on Android.

### Required implementation

1. Verify upstream source, model provenance, licence notices and exact release assets.
2. Build or obtain a reproducible Android ARM64 ncnn inference library and expose a small JNI/Kotlin API.
3. Add an explicit model manager: user-initiated HTTPS download, progress, SHA-256 verification, atomic install, retry and delete. Keep model files in app-private storage. Do not silently download large files.
4. Implement tiled image inference with memory limits; never load an entire huge image into multiple full-resolution copies.
5. Add an editor action that runs actual inference off the main thread, shows progress/cancel/error, preserves the source and saves the enhanced output separately.
6. Benchmark output dimensions, runtime, peak memory, heat and battery on the OnePlus 13R. Compare output against the original and reject crashes or corrupted output.
7. Test airplane-mode inference after the model is installed; photos and prompts must never be uploaded.

### Quality limits

The initial target is a true 4x model output. Larger output sizes may be created by an additional conventional resize, but must not be advertised as genuine 200x recovered detail. Super-resolution estimates plausible detail; it cannot recover information never captured by the sensor. Face enhancement must be a separate, opt-in stage and must not silently change identity.

## Phase 2 — train Ghost AI

1. Define a photo domain and quality target (natural portraits and everyday camera photos first).
2. Create a lawful, consented training/validation dataset with paired high-quality originals and synthetically degraded low-resolution versions. Keep people’s images private and obtain permission.
3. Fine-tune the selected Real-ESRGAN architecture using its published training pipeline on a GPU machine such as a temporary Colab GPU or another user-controlled GPU environment. Training is separate from Android inference; the phone is the deployment target, not the training workstation.
4. Evaluate on held-out images using visual review and objective metrics; watch for hallucinated facial features, plastic skin, ringing and oversharpening.
5. Export/convert the best checkpoint to ncnn, verify numerical/output parity and benchmark again on the phone.
6. Ship Ghost AI weights only after license review, reproducible conversion, checksum verification and on-device acceptance tests.

## Current implementation status

- CameraX camera and hardware-limited zoom control exist.
- Manual photo editor and two-photo reference UI exist.
- No super-resolution model, ncnn runtime, JNI bridge, model downloader or inference pipeline is currently integrated.
- Do not label any AI control as working until a real model processes a real photo end-to-end on the target phone.
- No app code should send source photos or prompts to a remote service.

## Acceptance checklist

- [ ] Model provenance and distribution terms reviewed.
- [ ] ARM64 Android inference library builds reproducibly.
- [ ] Model download verifies SHA-256 before install.
- [ ] Actual 4x model inference works on a selected photo.
- [ ] Original remains unchanged; output is saved separately.
- [ ] Airplane-mode inference works after model installation.
- [ ] No photo/prompt network upload during inference.
- [ ] Thermal, memory, speed and output-quality tests pass on OnePlus 13R.
- [ ] Ghost AI fine-tuned checkpoint passes the same tests.
