from __future__ import annotations

import json
import os
import shutil
import subprocess
import tempfile
import time
from pathlib import Path

from app.main import connect, iso, owner_hash

POLL_SECONDS = float(os.getenv("PORTER_RUNNER_POLL_SECONDS", "3"))
IMAGE = os.getenv("PORTER_GHIDRA_IMAGE", "porter-ghidra-worker:12.2-pinned")
WORK_ROOT = Path(os.getenv("PORTER_RUNNER_WORK_DIR", "/var/lib/porter-runner")).resolve()
MAX_JOB_SECONDS = int(os.getenv("PORTER_GHIDRA_TIMEOUT_SECONDS", "1200"))


def emit(db, job_id: str, owner: str, event: str, payload: dict) -> None:
    now = iso()
    db.execute(
        "INSERT INTO events(job_id, owner, event_type, payload_json, created_at) VALUES (?, ?, ?, ?, ?)",
        (job_id, owner, event, json.dumps(payload), now),
    )


def claim_one():
    with connect() as db:
        db.execute("BEGIN IMMEDIATE")
        row = db.execute(
            "SELECT j.*, u.storage_path, u.file_name FROM jobs j JOIN uploads u ON u.id=j.upload_id "
            "WHERE j.state='QUEUED' ORDER BY j.created_at LIMIT 1"
        ).fetchone()
        if row is None:
            db.commit()
            return None
        changed = db.execute(
            "UPDATE jobs SET state='ANALYZING', current_step='static-analysis', progress=0, "
            "updated_at=?, message='Runner inició el análisis estático.' WHERE id=? AND state='QUEUED'",
            (iso(), row["id"]),
        ).rowcount
        if changed != 1:
            db.rollback()
            return None
        emit(db, row["id"], row["owner"], "JOB_ANALYZING", {"engine": "Ghidra Headless"})
        db.commit()
        return dict(row)


def run_job(job: dict) -> None:
    job_id, owner = job["id"], job["owner"]
    input_path = Path(job["storage_path"]).resolve(strict=True)
    if not input_path.is_file():
        raise RuntimeError("Stored upload is missing or not a regular file.")
    WORK_ROOT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix=f"{job_id}-", dir=WORK_ROOT) as tmp:
        root = Path(tmp)
        output = root / "output"
        output.mkdir()
        output.chmod(0o777)
        command = [
            "docker", "run", "--rm", "--network", "none", "--read-only",
            "--memory", "4g", "--cpus", "2", "--pids-limit", "128",
            "--tmpfs", "/tmp:rw,nosuid,size=512m",
            "--tmpfs", "/home/porter:rw,nosuid,size=128m,uid=10001,gid=10001",
            "--mount", f"type=bind,src={input_path},dst=/work/input.bin,readonly",
            "--mount", f"type=bind,src={output},dst=/work/output",
            IMAGE, "--input", "/work/input.bin", "--output", "/work/output",
            "--timeout", str(MAX_JOB_SECONDS), "--max-cpu", "2",
        ]
        result = subprocess.run(command, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
            stderr=subprocess.PIPE, text=True, timeout=MAX_JOB_SECONDS + 180, check=False)
        report_path = output / "report.json"
        report = json.loads(report_path.read_text()) if report_path.exists() else None
        if result.returncode != 0 or not report or report.get("status") != "COMPLETED":
            detail = (report or {}).get("error") or result.stderr[-2000:] or "Ghidra worker failed."
            raise RuntimeError(detail)
        # Keep the diagnostic report in the private backend data area, not user-accessible.
        stored_reports = Path(os.getenv("PORTER_DATA_DIR", "./var")).resolve() / "reports" / owner_hash(owner)
        stored_reports.mkdir(parents=True, exist_ok=True)
        final_report = stored_reports / f"{job_id}.json"
        final_report.write_text(json.dumps(report, indent=2), encoding="utf-8")
        with connect() as db:
            now = iso()
            db.execute("UPDATE jobs SET state='NEEDS_INPUT', progress=100, current_step='static-analysis', "
                       "updated_at=?, message=? WHERE id=?",
                       (now, "Análisis estático terminado. El porte requiere etapas adicionales.", job_id))
            emit(db, job_id, owner, "STEP_COMPLETED", {"step_id": "static-analysis", "engine": "Ghidra Headless", "report_id": job_id})
            emit(db, job_id, owner, "JOB_NEEDS_INPUT", {"message": "Ghidra terminó. Todavía no existe un APK; faltan etapas de adaptación y compilación."})


def fail_job(job: dict, error: str) -> None:
    with connect() as db:
        now = iso()
        db.execute("UPDATE jobs SET state='FAILED', updated_at=?, message=? WHERE id=? AND state='ANALYZING'",
                   (now, error[:1000], job["id"]))
        emit(db, job["id"], job["owner"], "JOB_FAILED", {"message": error[:1000]})


def main() -> None:
    print("Porter Ghidra runner polling; Docker daemon and pinned image must be provisioned.", flush=True)
    while True:
        job = claim_one()
        if job is None:
            time.sleep(POLL_SECONDS)
            continue
        try:
            run_job(job)
        except Exception as exc:
            fail_job(job, f"Runner error: {type(exc).__name__}: {exc}")


if __name__ == "__main__":
    main()
