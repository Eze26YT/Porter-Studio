from __future__ import annotations

import hashlib
import os
import re
import sqlite3
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import jwt
from fastapi import Depends, FastAPI, Header, HTTPException, Request, Response, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from jwt import PyJWKClient
from pydantic import BaseModel, Field

APP_VERSION = "0.1.0"
DATA_DIR = Path(os.getenv("PORTER_DATA_DIR", "./var")).resolve()
DB_PATH = Path(os.getenv("PORTER_DATABASE_PATH", str(DATA_DIR / "porter.sqlite3"))).resolve()
MAX_UPLOAD = int(os.getenv("PORTER_MAX_UPLOAD_BYTES", str(1024 * 1024 * 1024)))
UPLOAD_TTL_MINUTES = 30
ALLOWED_STEP_IDS = {
    "deep-inspection", "static-analysis", "windows-debug", "compatibility-runtime",
    "graphics-diagnostics", "android-package", "elf-dependencies", "native-rebuild",
    "box64-runtime", "box86-runtime", "qemu-runtime", "qemu-fallback",
    "xex-analysis", "xenon-recomp", "android-adaptation", "android-build",
    "iso-index", "inner-analysis", "ruffle-runtime", "android-wrapper",
}
bearer = HTTPBearer(auto_error=False)
_jwks: PyJWKClient | None = None

app = FastAPI(title="Porter Studio API", version=APP_VERSION)


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def iso(value: datetime | None = None) -> str:
    return (value or utcnow()).isoformat()


def connect() -> sqlite3.Connection:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(DB_PATH, timeout=30)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA foreign_keys=ON")
    return db


def init_db() -> None:
    with connect() as db:
        db.executescript("""
        CREATE TABLE IF NOT EXISTS uploads (
          id TEXT PRIMARY KEY, owner TEXT NOT NULL, file_name TEXT NOT NULL,
          expected_size INTEGER NOT NULL, expected_sha256 TEXT NOT NULL,
          state TEXT NOT NULL, storage_path TEXT NOT NULL, expires_at TEXT NOT NULL,
          created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS jobs (
          id TEXT PRIMARY KEY, owner TEXT NOT NULL, upload_id TEXT NOT NULL,
          state TEXT NOT NULL, progress INTEGER NOT NULL DEFAULT 0,
          current_step TEXT, plan_json TEXT NOT NULL, idempotency_key TEXT NOT NULL,
          created_at TEXT NOT NULL, updated_at TEXT NOT NULL, message TEXT NOT NULL,
          UNIQUE(owner, idempotency_key),
          FOREIGN KEY(upload_id) REFERENCES uploads(id)
        );
        CREATE TABLE IF NOT EXISTS events (
          id INTEGER PRIMARY KEY AUTOINCREMENT, job_id TEXT NOT NULL,
          owner TEXT NOT NULL, event_type TEXT NOT NULL, payload_json TEXT NOT NULL,
          created_at TEXT NOT NULL, FOREIGN KEY(job_id) REFERENCES jobs(id)
        );
        CREATE INDEX IF NOT EXISTS idx_jobs_owner_created ON jobs(owner, created_at);
        CREATE INDEX IF NOT EXISTS idx_events_job_id ON events(job_id, id);
        """)


@app.on_event("startup")
def startup() -> None:
    init_db()


def authenticated_user(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer),
) -> str:
    global _jwks
    issuer = os.getenv("JWT_ISSUER")
    audience = os.getenv("JWT_AUDIENCE")
    jwks_url = os.getenv("JWT_JWKS_URL")
    if not (issuer and audience and jwks_url):
        raise HTTPException(status_code=503, detail="La autenticación OIDC todavía no está configurada.")
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise HTTPException(status_code=401, detail="Se requiere un token Bearer.")
    try:
        if _jwks is None:
            _jwks = PyJWKClient(jwks_url, cache_keys=True)
        signing_key = _jwks.get_signing_key_from_jwt(credentials.credentials)
        claims = jwt.decode(
            credentials.credentials, signing_key.key, algorithms=["RS256", "ES256"],
            issuer=issuer, audience=audience, options={"require": ["exp", "iat", "sub"]},
        )
        subject = claims.get("sub")
        if not isinstance(subject, str) or not subject or len(subject) > 255:
            raise ValueError("invalid subject")
        return subject
    except Exception:
        raise HTTPException(status_code=401, detail="Token inválido o vencido.")


class UploadRequest(BaseModel):
    file_name: str = Field(min_length=1, max_length=255)
    content_length: int = Field(gt=0)
    sha256: str = Field(pattern=r"^[a-fA-F0-9]{64}$")


class JobRequest(BaseModel):
    upload_id: str
    file_name: str = Field(min_length=1, max_length=255)
    sha256: str = Field(pattern=r"^[a-fA-F0-9]{64}$")
    detected_format: str = Field(min_length=1, max_length=80)
    architecture: str = Field(min_length=1, max_length=80)
    target: str = Field(default="Android ARM64", max_length=80)
    plan_version: int = Field(default=1, ge=1)
    plan: dict[str, Any]


def safe_name(value: str) -> str:
    name = Path(value.replace("\\", "/")).name
    name = re.sub(r"[^A-Za-z0-9._ -]", "_", name).strip(" .")
    return (name or "upload.bin")[:255]


def owned_upload(db: sqlite3.Connection, upload_id: str, owner: str) -> sqlite3.Row:
    row = db.execute("SELECT * FROM uploads WHERE id=? AND owner=?", (upload_id, owner)).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Archivo no encontrado.")
    return row


def owned_job(db: sqlite3.Connection, job_id: str, owner: str) -> sqlite3.Row:
    row = db.execute("SELECT * FROM jobs WHERE id=? AND owner=?", (job_id, owner)).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Trabajo no encontrado.")
    return row


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "version": APP_VERSION}


@app.post("/v1/uploads", status_code=status.HTTP_201_CREATED)
def create_upload(payload: UploadRequest, owner: str = Depends(authenticated_user)) -> dict[str, Any]:
    if payload.content_length > MAX_UPLOAD:
        raise HTTPException(status_code=413, detail=f"El límite actual es {MAX_UPLOAD} bytes.")
    upload_id = "upl_" + uuid.uuid4().hex
    expires = utcnow() + timedelta(minutes=UPLOAD_TTL_MINUTES)
    path = DATA_DIR / "uploads" / owner_hash(owner) / f"{upload_id}.blob"
    with connect() as db:
        db.execute(
            "INSERT INTO uploads VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (upload_id, owner, safe_name(payload.file_name), payload.content_length,
             payload.sha256.lower(), "PENDING", str(path), iso(expires), iso()),
        )
    return {
        "upload_id": upload_id,
        "upload_url": f"/v1/uploads/{upload_id}/content",
        "expires_at": iso(expires),
        "max_bytes": MAX_UPLOAD,
    }


def owner_hash(owner: str) -> str:
    return hashlib.sha256(owner.encode("utf-8")).hexdigest()[:24]


@app.put("/v1/uploads/{upload_id}/content")
async def put_upload(
    upload_id: str, request: Request, owner: str = Depends(authenticated_user),
) -> dict[str, Any]:
    with connect() as db:
        row = owned_upload(db, upload_id, owner)
        if row["state"] != "PENDING" or datetime.fromisoformat(row["expires_at"]) < utcnow():
            raise HTTPException(status_code=409, detail="El enlace de carga venció o ya fue utilizado.")
        expected_size, expected_hash, path = row["expected_size"], row["expected_sha256"], Path(row["storage_path"])
        changed = db.execute(
            "UPDATE uploads SET state='UPLOADING' WHERE id=? AND owner=? AND state='PENDING'",
            (upload_id, owner),
        ).rowcount
        if changed != 1:
            raise HTTPException(status_code=409, detail="La carga ya está en curso o fue utilizada.")
    declared_length = request.headers.get("content-length")
    if declared_length:
        try:
            if int(declared_length) != expected_size:
                raise HTTPException(status_code=400, detail="El tamaño enviado no coincide.")
        except ValueError:
            raise HTTPException(status_code=400, detail="Content-Length inválido.")
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(".part")
    digest, total = hashlib.sha256(), 0
    try:
        with temp.open("wb") as output:
            async for chunk in request.stream():
                total += len(chunk)
                if total > expected_size or total > MAX_UPLOAD:
                    raise HTTPException(status_code=413, detail="El archivo supera el tamaño declarado.")
                digest.update(chunk)
                output.write(chunk)
        if total != expected_size:
            raise HTTPException(status_code=400, detail="La carga quedó incompleta.")
        if digest.hexdigest() != expected_hash:
            raise HTTPException(status_code=422, detail="SHA-256 incorrecto; el archivo no fue aceptado.")
        temp.replace(path)
        with connect() as db:
            db.execute("UPDATE uploads SET state='READY' WHERE id=? AND owner=?", (upload_id, owner))
        return {"upload_id": upload_id, "state": "READY", "sha256": digest.hexdigest(), "size": total}
    except Exception:
        temp.unlink(missing_ok=True)
        with connect() as db:
            db.execute(
                "UPDATE uploads SET state='PENDING' WHERE id=? AND owner=? AND state='UPLOADING'",
                (upload_id, owner),
            )
        raise


@app.post("/v1/jobs", status_code=status.HTTP_202_ACCEPTED)
def create_job(
    payload: JobRequest,
    idempotency_key: str = Header(alias="Idempotency-Key", min_length=8, max_length=128),
    owner: str = Depends(authenticated_user),
) -> dict[str, Any]:
    plan = payload.plan
    route_name = plan.get("route_name")
    step_ids = plan.get("step_ids")
    if not isinstance(route_name, str) or not route_name or not isinstance(step_ids, list) or not step_ids:
        raise HTTPException(status_code=422, detail="Plan inválido.")
    if len(step_ids) > 40 or any(not isinstance(x, str) or x not in ALLOWED_STEP_IDS for x in step_ids):
        raise HTTPException(status_code=422, detail="El plan contiene etapas no permitidas.")
    with connect() as db:
        existing = db.execute(
            "SELECT * FROM jobs WHERE owner=? AND idempotency_key=?", (owner, idempotency_key)
        ).fetchone()
        if existing:
            return job_response(existing)
        upload = owned_upload(db, payload.upload_id, owner)
        if upload["state"] != "READY" or upload["expected_sha256"] != payload.sha256.lower():
            raise HTTPException(status_code=409, detail="El archivo no está listo o su hash no coincide.")
        if safe_name(payload.file_name) != upload["file_name"]:
            raise HTTPException(status_code=422, detail="El nombre del archivo no coincide con la carga.")
        job_id, now = "job_" + uuid.uuid4().hex, iso()
        # Only the first verified Ghidra static-analysis stage can be queued.
        # Other stages remain blocked; this is not a full porting pipeline.
        ghidra_supported = (
            "static-analysis" in step_ids
            and payload.detected_format.lower() in {"elf", "linux elf", "windows pe", "pe", "exe"}
        )
        state = "QUEUED" if ghidra_supported else "BLOCKED"
        message = (
            "En cola para análisis estático Ghidra."
            if ghidra_supported
            else "Este plan todavía no tiene un runner habilitado para sus etapas."
        )
        plan_json = __import__("json").dumps({
            "route_name": route_name, "step_ids": step_ids, "detected_format": payload.detected_format,
            "architecture": payload.architecture, "target": payload.target, "plan_version": payload.plan_version,
            "engine": "ghidra" if ghidra_supported else None,
        })
        db.execute(
            "INSERT INTO jobs VALUES (?, ?, ?, ?, 0, NULL, ?, ?, ?, ?, ?)",
            (job_id, owner, payload.upload_id, state, plan_json, idempotency_key, now, now, message),
        )
        db.execute(
            "INSERT INTO events(job_id, owner, event_type, payload_json, created_at) VALUES (?, ?, ?, ?, ?)",
            (job_id, owner, ("JOB_QUEUED" if state == "QUEUED" else "JOB_BLOCKED"), __import__("json").dumps({"message": message}), now),
        )
        return job_response(db.execute("SELECT * FROM jobs WHERE id=?", (job_id,)).fetchone())


def job_response(row: sqlite3.Row) -> dict[str, Any]:
    return {
        "job_id": row["id"], "state": row["state"], "progress_percent": row["progress"],
        "current_step": row["current_step"], "message": row["message"],
        "created_at": row["created_at"], "updated_at": row["updated_at"],
    }


@app.get("/v1/jobs/{job_id}")
def get_job(job_id: str, owner: str = Depends(authenticated_user)) -> dict[str, Any]:
    with connect() as db:
        return job_response(owned_job(db, job_id, owner))


@app.get("/v1/jobs/{job_id}/events")
def get_events(job_id: str, after: int = 0, owner: str = Depends(authenticated_user)) -> dict[str, Any]:
    with connect() as db:
        owned_job(db, job_id, owner)
        rows = db.execute(
            "SELECT id, event_type, payload_json, created_at FROM events WHERE job_id=? AND owner=? AND id>? ORDER BY id LIMIT 500",
            (job_id, owner, after),
        ).fetchall()
        import json
        return {"events": [{"event_id": r["id"], "type": r["event_type"], "payload": json.loads(r["payload_json"]), "created_at": r["created_at"]} for r in rows]}


@app.post("/v1/jobs/{job_id}/cancel")
def cancel_job(job_id: str, owner: str = Depends(authenticated_user)) -> dict[str, Any]:
    with connect() as db:
        row = owned_job(db, job_id, owner)
        if row["state"] in {"COMPLETED", "FAILED", "CANCELLED"}:
            return job_response(row)
        now, message = iso(), "Trabajo cancelado por el usuario."
        db.execute("UPDATE jobs SET state='CANCELLED', updated_at=?, message=? WHERE id=?", (now, message, job_id))
        db.execute(
            "INSERT INTO events(job_id, owner, event_type, payload_json, created_at) VALUES (?, ?, ?, ?, ?)",
            (job_id, owner, "JOB_CANCELLED", '{"message":"Trabajo cancelado por el usuario."}', now),
        )
        return job_response(db.execute("SELECT * FROM jobs WHERE id=?", (job_id,)).fetchone())


@app.get("/v1/jobs/{job_id}/artifact")
def get_artifact(job_id: str, owner: str = Depends(authenticated_user)) -> Response:
    with connect() as db:
        owned_job(db, job_id, owner)
    raise HTTPException(status_code=409, detail="No hay artefactos: el runner y la validación de APK todavía no están conectados.")

@app.get("/v1/jobs/{job_id}/report")
def get_analysis_report(job_id: str, owner: str = Depends(authenticated_user)) -> dict[str, Any]:
    with connect() as db:
        row = owned_job(db, job_id, owner)
        if row["state"] not in {"NEEDS_INPUT", "COMPLETED"}:
            raise HTTPException(status_code=409, detail="El análisis todavía no terminó.")
    report_path = DATA_DIR / "reports" / owner_hash(owner) / f"{job_id}.json"
    if not report_path.is_file():
        raise HTTPException(status_code=404, detail="Informe de análisis no encontrado.")
    import json
    return json.loads(report_path.read_text(encoding="utf-8"))
