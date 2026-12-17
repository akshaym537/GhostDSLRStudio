import asyncio
import io

import pytest
from PIL import Image
from starlette.datastructures import UploadFile as StarletteUploadFile

import app as api


class FakeBox:
    def tolist(self):
        return [10.0, 12.0, 80.0, 90.0]


class FakeScore:
    def __float__(self):
        return 0.93


class FakeProcessor:
    def __call__(self, **kwargs):
        return FakeInputs()

    def post_process_grounded_object_detection(self, *args, **kwargs):
        return [{
            "labels": ["bottle"],
            "scores": [FakeScore()],
            "boxes": [FakeBox()],
        }]


class FakeInputs(dict):
    input_ids = None

    def to(self, device):
        return self


class FakeModel:
    def __call__(self, **kwargs):
        return object()


def upload(data, content_type="image/png"):
    return StarletteUploadFile(filename="test.png", file=io.BytesIO(data), headers={"content-type": content_type})


def png_bytes():
    image = Image.new("RGB", (100, 120), "white")
    out = io.BytesIO()
    image.save(out, format="PNG")
    return out.getvalue()


def test_health_reports_model_readiness():
    old_processor, old_model = api.processor, api.model
    try:
        api.processor, api.model = FakeProcessor(), FakeModel()
        result = api.health()
        assert result["status"] == "ok"
        assert result["model_ready"] is True
    finally:
        api.processor, api.model = old_processor, old_model


def test_rejects_non_image_upload():
    with pytest.raises(api.HTTPException) as exc:
        asyncio.run(api.detect(upload(b"not-image", "text/plain")))
    assert exc.value.status_code == 415


def test_rejects_invalid_threshold():
    with pytest.raises(api.HTTPException) as exc:
        asyncio.run(api.detect(upload(png_bytes()), box_threshold=1.5))
    assert exc.value.status_code == 400


def test_rejects_oversized_upload():
    with pytest.raises(api.HTTPException) as exc:
        asyncio.run(api.detect(upload(b"x" * (15 * 1024 * 1024 + 1))))
    assert exc.value.status_code == 413


def test_rejects_corrupt_image():
    with pytest.raises(api.HTTPException) as exc:
        asyncio.run(api.detect(upload(b"not-a-real-image")))
    assert exc.value.status_code == 400


def test_detection_returns_valid_boxes_and_scores():
    old_processor, old_model = api.processor, api.model
    try:
        api.processor, api.model = FakeProcessor(), FakeModel()
        result = asyncio.run(api.detect(upload(png_bytes())))
        assert result["image_width"] == 100
        assert result["image_height"] == 120
        assert len(result["objects"]) == 1
        item = result["objects"][0]
        assert item["label"] == "bottle"
        assert 0.0 <= item["confidence"] <= 1.0
        x1, y1, x2, y2 = item["box_xyxy"]
        assert 0 <= x1 < x2 <= 100
        assert 0 <= y1 < y2 <= 120
    finally:
        api.processor, api.model = old_processor, old_model
