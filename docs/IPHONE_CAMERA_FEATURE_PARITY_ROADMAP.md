# Ghost DSLR Studio — iPhone-style Camera Feature Parity Roadmap

## Product goal

Build a premium Android camera and photo studio inspired by the breadth and usability of Apple's iPhone Camera and Photos workflows. This is a feature-parity goal, not a claim that Android can reproduce Apple's proprietary sensor pipeline, Apple ProRAW, ProRes implementation, LiDAR, or spatial capture hardware.

Primary validation device: OnePlus 13R, Android 17 as reported by the project owner. All device-specific capabilities must be discovered at runtime through Camera2/CameraX and tested on the actual phone. Other Android devices should degrade gracefully.

## Feature inventory

### A. Core capture experience
- Photo capture with high-quality still capture and shutter feedback.
- Video recording with resolution and frame-rate choices exposed only when supported.
- Quick video capture from the photo screen (QuickTake-style interaction).
- Front/rear camera switching.
- Hardware-backed lens selection and zoom steps; never advertise a lens that is not present.
- Pinch zoom and a smooth zoom slider.
- Tap-to-focus, autofocus state, AE/AF lock where supported.
- Exposure compensation control.
- Flash Auto / On / Off when the camera exposes those modes; torch as a separate continuous light control.
- Self-timer, volume-key shutter, aspect ratio choices and capture sound setting where permitted.
- Grid, horizon/level indicator, composition guides.
- Preserve Settings so selected mode, zoom, flash, timer, style and exposure can persist.

### B. Photo modes
- Standard Photo.
- Portrait photo with hardware bokeh extension when available; otherwise on-device person segmentation and depth-aware software blur.
- Portrait depth/blur strength adjustment and subject-edge refinement.
- Portrait lighting looks: Natural, Studio, Contour, Stage/Mono-style effects, implemented as local image processing and clearly labelled as software effects.
- Night mode using multi-frame capture/alignment/denoise, not merely brightening a single frame.
- Panorama with guided capture and stitching.
- Macro mode only when a real macro/ultrawide focus path is available; otherwise close-focus support is reported honestly.
- Live Photo-style short pre/post shutter clip, subject to CameraX video/capture pipeline feasibility.
- HDR photo pipeline using supported Camera2 dynamic-range capabilities and/or multi-frame exposure fusion.

### C. Video modes
- Standard video with supported resolution, FPS, codec and stabilization controls.
- Cinematic video with subject tracking, depth-aware background blur and editable focus transitions (software implementation).
- Slow motion using supported high-FPS capture modes.
- Time-lapse with interval controls and stable output.
- Action-style stabilization using supported optical/electronic stabilization; do not promise gimbal-level results.
- QuickTake-style recording from Photo mode.
- Pause/resume recording and still-photo capture during video where the pipeline permits.
- Optional dual-camera/front-and-rear recording only if simultaneous camera access is supported by the device.
- HDR video / 10-bit / HEVC options only when advertised by the device encoder and camera.

### D. Photographic looks and image processing
- Photographic Styles: Natural, Vivid, Warm, Cool, Rich/Contrast and custom user presets.
- Preview and saved image must use the same selected look; the original capture remains untouched.
- Smart HDR-style highlight/shadow preservation using multi-frame fusion where possible.
- Local tone mapping, white balance, skin-tone-aware colour protection, denoise and sharpening.
- Night multi-frame denoise and motion-aware frame selection.
- Lens distortion and shading correction when calibration/metadata is available.
- Optional HEIF/JPEG and DNG capture when supported; DNG is the Android-friendly RAW equivalent, not Apple ProRAW.
- Save original and edited/exported copies separately.

### E. Pro camera controls
- ISO, shutter time, manual focus distance, white balance and exposure compensation when the active Camera2 camera exposes manual sensor controls.
- Histogram, highlight clipping warning, focus peaking and zebra exposure guides.
- RAW/DNG toggle only when RAW_SENSOR output is supported.
- Manual video controls only where Camera2/encoder support the requested combination.
- Capability panel showing why a control is unavailable on a particular lens/device.

### F. Editor / Photos-style workflow
- Non-destructive edits with undo/redo and before/after compare.
- Adjustments: exposure, brilliance/brightness, contrast, highlights, shadows, black point, saturation, vibrance, warmth, tint, sharpness, definition, noise reduction and vignette.
- Filters and photographic styles.
- Crop, rotate, straighten, flip and perspective correction.
- Portrait depth and lighting adjustments when a valid depth/segmentation mask exists.
- Export size/quality choices, including original resolution and 2K/4K output when source and memory allow.
- Optional watermark and metadata handling.
- Never overwrite the source image.

### G. AI and computational photography
- On-device person segmentation for live and saved portrait blur.
- Subject tracking and cinematic focus transitions.
- Face-aware exposure and skin-tone protection without changing identity.
- Object cleanup / generative removal only after a real on-device model is integrated and evaluated.
- Super-resolution only after a real model is integrated; do not label ordinary resizing as AI upscaling.
- Private on-device inference: user photos stay on the phone.

### H. Device and platform capability differences
The following are not universal app features and must not be promised without hardware support:
- Apple ProRAW and Apple ProRes are Apple formats/pipelines. Android equivalents are DNG RAW and supported HEVC/H.264/10-bit recording, not exact clones.
- Spatial photos/video require compatible multi-camera geometry, calibration and a supported playback target; ordinary single-camera phones cannot create equivalent spatial capture.
- LiDAR depth capture requires LiDAR hardware. Software segmentation is an alternative, not LiDAR.
- Optical zoom, macro, high frame rates, HDR video, RAW and simultaneous multi-camera capture depend on the exact phone and active lens.
- Night mode, multi-frame HDR and cinematic blur require careful performance/thermal testing and may take longer than a normal shutter.

## Current repository baseline (audited 2026-12-18)

Existing code found on `main`:
- CameraX preview and still capture.
- Front/rear camera switch.
- Flash toggle and torch toggle.
- PHOTO, PRO and PORTRAIT mode buttons.
- Tap-to-focus.
- Exposure compensation and zoom sliders in PRO mode.
- CameraX Bokeh extension selection when available.
- ML Kit selfie segmentation path for software portrait preview/capture.
- Five photographic style labels: Natural, Vivid, Warm, Cool and Rich.
- A photo editor with source/reference photo selection, exposure/contrast/saturation/warmth adjustments, reference-look matching, colour-processing functions, original preview and separate JPEG save.
- A device diagnostics/test-lab screen.

Important implementation gaps discovered:
- The camera UI currently exposes only PHOTO/PRO/PORTRAIT; there are no complete Video, Cinematic, Slo-Mo, Time-lapse or Panorama capture flows.
- The current camera style preview is a custom ImageAnalysis overlay; validate that preview and saved output match and that portrait/style processing do not conflict.
- The current portrait software path uses person segmentation, not a true sensor depth map; hair/edge quality and frame rate need device testing.
- The editor's available controls are narrower than the complete adjustment list above; undo/redo, crop, perspective and depth editing are not yet established as complete.
- Current build config is compileSdk 35, targetSdk 35, minSdk 26. Do not change SDK levels or dependencies without checking plugin compatibility and build results.
- README status text is stale relative to the current CameraActivity and should be reconciled after the next verified release.
- A successful CI build does not replace on-device camera, thermal, quality and permission tests.

## Delivery order and acceptance gates

### Phase 0 — audit and stable foundation
1. Keep the current main branch buildable.
2. Add runtime camera capability discovery and a visible support matrix.
3. Separate camera UI, Camera2 capability service, capture pipeline, image processing and editor state.
4. Add instrumentation/manual test checklist for OnePlus 13R.
Acceptance: no fake enabled controls; unsupported features are hidden or clearly disabled with a reason.

### Phase 1 — complete everyday iPhone-style camera
1. Modern camera layout and mode selector.
2. Photo controls: flash auto/on/off, timer, aspect ratio, grid, level, exposure and preserve settings.
3. Video recording, QuickTake-style capture, supported resolution/FPS selector.
4. Panorama capture and stitching.
Acceptance: every visible control works end-to-end; original files and metadata are preserved where appropriate.

### Phase 2 — computational photo quality
1. Consistent photographic styles in both preview and saved output.
2. Multi-frame HDR and low-light Night mode.
3. Portrait depth slider, segmentation edge refinement and portrait lighting.
4. Macro/lens switching based on actual camera capabilities.
Acceptance: paired test scenes on OnePlus 13R; no false feature claims; compare detail, noise, motion artifacts and skin tones.

### Phase 3 — advanced video
1. Slo-Mo and Time-lapse.
2. Cinematic video with subject tracking and focus transitions.
3. Stabilization and optional dual-camera capture where supported.
4. Supported HDR/10-bit codecs and quality controls.
Acceptance: recorded file metadata matches the selected mode; thermal and sustained-recording tests pass.

### Phase 4 — professional capture and editor parity
1. Manual ISO/shutter/focus/WB and histogram/focus peaking/zebras.
2. DNG RAW where supported.
3. Full non-destructive editor with undo/redo, crop/rotate/perspective and depth controls.
4. Export presets and metadata controls.
Acceptance: RAW is a real DNG sensor capture; edits are reproducible and never overwrite originals.

### Phase 5 — AI studio features
1. On-device subject/face-aware tools.
2. Object removal and super-resolution after model provenance, licensing and model-performance checks.
3. Offline inference, memory/thermal limits and quality acceptance.
Acceptance: real model inference on OnePlus 13R; no placeholder AI claims; photos remain on-device.

## Engineering rules
- Work in small feature branches and merge only after CI passes.
- Do not label a feature complete based on a button or placeholder.
- Use Camera2/CameraX capability queries at runtime; do not hardcode OnePlus-only assumptions into shared logic.
- Keep original capture files unchanged; derived images/videos are separate outputs.
- Never upload user photos to a server for inference.
- Benchmark frame rate, memory, battery and thermal behaviour on the target phone.
- Keep a visible reason for unsupported hardware features and test front and rear cameras independently.
