#!/usr/bin/env python3
"""Run GHOST AI automated checks; optionally load the real model."""
import argparse
import json
import platform
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent
parser = argparse.ArgumentParser(description="GHOST AI Self-Test")
parser.add_argument("--load-model", action="store_true",
                    help="Download/load Grounding DINO and verify real model startup")
args = parser.parse_args()

report = {
    "engine": "GHOST AI Self-Test",
    "started_at": datetime.now(timezone.utc).isoformat(),
    "python": sys.version.split()[0],
    "platform": platform.platform(),
    "checks": [],
}

def record(name, status, detail):
    report["checks"].append({"name": name, "status": status, "detail": str(detail)})

for module in ("fastapi", "torch", "transformers", "PIL", "pytest", "multipart"):
    try:
        __import__(module)
        record("dependency:" + module, "PASS", "import successful")
    except Exception as exc:
        record("dependency:" + module, "FAIL", repr(exc))

try:
    import torch
    record("compute-device", "PASS", "cuda" if torch.cuda.is_available() else "cpu")
except Exception as exc:
    record("compute-device", "FAIL", repr(exc))

try:
    import app
    record("api-import", "PASS", "FastAPI app imported")
    if args.load_model:
        try:
            app.load_model()
            ready = app.model is not None and app.processor is not None
            record("real-model-load", "PASS" if ready else "FAIL",
                   "Grounding DINO loaded" if ready else "model/processor missing")
        except Exception as exc:
            record("real-model-load", "FAIL", repr(exc))
    else:
        record("real-model-load", "SKIP",
               "Use --load-model to download/load the real model; mock tests run separately")
except Exception as exc:
    record("api-import", "FAIL", repr(exc))

run = subprocess.run(
    [sys.executable, "-m", "pytest", "-q", str(ROOT / "tests")],
    cwd=ROOT, text=True, capture_output=True
)
record("automated-api-tests", "PASS" if run.returncode == 0 else "FAIL",
       (run.stdout + run.stderr).strip())

report["finished_at"] = datetime.now(timezone.utc).isoformat()
report["summary"] = {
    "passed": sum(c["status"] == "PASS" for c in report["checks"]),
    "failed": sum(c["status"] == "FAIL" for c in report["checks"]),
    "skipped": sum(c["status"] == "SKIP" for c in report["checks"]),
    "total": len(report["checks"]),
}
out = ROOT / "self-test-report.json"
out.write_text(json.dumps(report, indent=2), encoding="utf-8")
print(json.dumps(report, indent=2))
print(f"Report saved to: {out}")
sys.exit(1 if report["summary"]["failed"] else 0)
