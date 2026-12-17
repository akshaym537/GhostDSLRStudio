# GHOST AI Object Intelligence Server

Cloud API for prompt-guided object recognition using Grounding DINO. It accepts a photo and text prompt, then returns detected object labels, confidence scores and pixel bounding boxes. The model runs on the server, not inside the Android APK.

## Endpoints

- `GET /health` — readiness and model/device information.
- `POST /v1/detect` — multipart form with `image` and optional `prompt`, `box_threshold`, `text_threshold`.

Example prompt: `a red car. a person. a wooden chair. a flower.`

## Run with Docker

A CUDA-capable GPU server is recommended. From this folder:

```bash
docker build -t ghost-ai-object-server .
docker run --gpus all -p 8000:8000 ghost-ai-object-server
```

Then open `http://localhost:8000/docs`.

## Important

This first server milestone provides open-vocabulary object detection and bounding boxes. It does not yet produce pixel-accurate masks, diagnose damage, or repair images. Those require a segmentation stage (for example SAM 2) and a separate inpainting/repair model. Recognition depends on the prompt and image quality; no model can promise detection of literally every object. Do not expose this API publicly without authentication, upload limits, rate limiting, TLS, and a privacy/retention policy. Keep provider/model credentials on the server, never in the APK.
