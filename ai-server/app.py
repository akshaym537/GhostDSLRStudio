import io
import os
import torch
from PIL import Image
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import Response
from transformers import AutoProcessor, AutoModelForZeroShotObjectDetection

MODEL_ID = os.getenv("GROUNDING_DINO_MODEL", "IDEA-Research/grounding-dino-tiny")
DEVICE = "cuda" if torch.cuda.is_available() else "cpu"
app = FastAPI(title="GHOST AI Object Intelligence API", version="0.1.0")
processor = None
model = None

@app.on_event("startup")
def load_model():
    global processor, model
    processor = AutoProcessor.from_pretrained(MODEL_ID)
    model = AutoModelForZeroShotObjectDetection.from_pretrained(MODEL_ID).to(DEVICE)
    model.eval()

@app.get("/health")
def health():
    ready = processor is not None and model is not None
    return {
        "status": "ok" if ready else "starting",
        "model_ready": ready,
        "model": MODEL_ID,
        "device": DEVICE,
    }

@app.post("/v1/detect")
async def detect(
    image: UploadFile = File(...),
    prompt: str = Form("person. car. flower. animal. furniture. object."),
    box_threshold: float = Form(0.30),
    text_threshold: float = Form(0.25),
):
    if not image.content_type or not image.content_type.startswith("image/"):
        raise HTTPException(415, "Upload a valid image")
    if not 0.05 <= box_threshold <= 0.95 or not 0.05 <= text_threshold <= 0.95:
        raise HTTPException(400, "Thresholds must be between 0.05 and 0.95")
    raw = await image.read()
    if len(raw) > 15 * 1024 * 1024:
        raise HTTPException(413, "Image must be 15 MB or smaller")
    try:
        photo = Image.open(io.BytesIO(raw)).convert("RGB")
    except Exception:
        raise HTTPException(400, "Could not decode image")
    inputs = processor(images=photo, text=prompt, return_tensors="pt").to(DEVICE)
    with torch.inference_mode():
        outputs = model(**inputs)
    result = processor.post_process_grounded_object_detection(
        outputs, inputs.input_ids,
        box_threshold=box_threshold,
        text_threshold=text_threshold,
        target_sizes=[(photo.height, photo.width)]
    )[0]
    objects = []
    for label, score, box in zip(result["labels"], result["scores"], result["boxes"]):
        x1, y1, x2, y2 = [round(float(v), 2) for v in box.tolist()]
        objects.append({
            "label": str(label),
            "confidence": round(float(score), 4),
            "box_xyxy": [x1, y1, x2, y2]
        })
    return {
        "image_width": photo.width,
        "image_height": photo.height,
        "model": MODEL_ID,
        "device": DEVICE,
        "objects": objects,
        "note": "Open-vocabulary detection is prompt-guided; it cannot guarantee recognition of every possible object."
    }
