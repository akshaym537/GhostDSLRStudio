#!/usr/bin/env python3
"""Run the GHOST AI server's automated self-test suite."""
import json
import os
import platform
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent
report = {
    "engine": "GHOST AI Self-Test",
    "started_at": datetime.now(timezone.utc).isoformat(),
    "python": sys.version.split()[0],
    "platform": platform.platform(),
    "checks": [],
}

def record(name, passed, detail):
    report["checks"].append({"name": name, "status": "PASS" if passed else "FAIL", "detail": str(detail)})

for module in ("fastapi", "torch", "transformers", "PIL", "pytest", "multipart"):
    try:
        __import__(module)
        record("dependency:" + module, True, "import successful")
    except Exception as exc:
        record("dependency:" + module, False, repr(exc))

try:
    import torch
    record("compute-device", True, "cuda" if torch.cuda.is_available() else "cpu")
except Exception as exc:
    record("compute-device", False, repr(exc))

try:
    import app
    record("api-import", True, "FastAPI app imported")
    record("model-loaded", app.model is not None and app.processor is not None,
           "model and processor loaded" if app.model is not None and app.processor is not None
           else "model is not loaded; run the server once or use --live-model")
except Exception as exc:
    record("api-import", False, repr(exc))

run = subprocess.run(
    [sys.executable, "-m", "pytest", "-q", str(ROOT / "tests")],
    cwd=ROOT, text=True, capture_output=True
)
record("automated-api-tests", run.returncode == 0, (run.stdout + run.stderr).strip())

report["finished_at"] = datetime.now(timezone.utc).isoformat()
report["summary"] = {
    "passed": sum(c["status"] == "PASS" for c in report["checks"]),
    "failed": sum(c["status"] == "FAIL" for c in report["checks"]),
    "total": len(report["checks"]),
}
out = ROOT / "self-test-report.json"
out.write_text(json.dumps(report, indent=2), encoding="utf-8")
print(json.dumps(report, indent=2))
print(f"Report saved to: {out}")
sys.exit(1 if report["summary"]["failed"] else 0)
