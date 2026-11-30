import hashlib

from fastapi.testclient import TestClient

from app import main


def setup_client(tmp_path, monkeypatch):
    monkeypatch.setattr(main, "DATA_DIR", tmp_path / "data")
    monkeypatch.setattr(main, "DB_PATH", tmp_path / "data" / "test.sqlite3")
    main.init_db()
    main.app.dependency_overrides[main.authenticated_user] = lambda: "test-user"
    return TestClient(main.app)


def teardown_client(client):
    client.close()
    main.app.dependency_overrides.clear()


def test_upload_verifies_size_and_sha256(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    try:
        content = b"sample executable bytes"
        digest = hashlib.sha256(content).hexdigest()
        slot = client.post("/v1/uploads", json={
            "file_name": "../../unsafe name.exe",
            "content_length": len(content),
            "sha256": digest,
        })
        assert slot.status_code == 201
        upload_id = slot.json()["upload_id"]

        uploaded = client.put(f"/v1/uploads/{upload_id}/content", content=content)
        assert uploaded.status_code == 200
        assert uploaded.json()["state"] == "READY"
        assert uploaded.json()["sha256"] == digest

        with main.connect() as db:
            row = db.execute("SELECT file_name, state FROM uploads WHERE id=?", (upload_id,)).fetchone()
        assert row["file_name"] == "unsafe name.exe"
        assert row["state"] == "READY"
    finally:
        teardown_client(client)


def test_upload_rejects_hash_mismatch(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    try:
        content = b"not the declared content"
        slot = client.post("/v1/uploads", json={
            "file_name": "game.exe",
            "content_length": len(content),
            "sha256": "0" * 64,
        })
        upload_id = slot.json()["upload_id"]
        result = client.put(f"/v1/uploads/{upload_id}/content", content=content)
        assert result.status_code == 422
    finally:
        teardown_client(client)


def test_job_is_blocked_until_runner_exists_and_idempotent(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    try:
        content = b"metadata only"
        digest = hashlib.sha256(content).hexdigest()
        slot = client.post("/v1/uploads", json={
            "file_name": "game.exe", "content_length": len(content), "sha256": digest,
        }).json()
        client.put(slot["upload_url"], content=content)
        payload = {
            "upload_id": slot["upload_id"], "file_name": "game.exe", "sha256": digest,
            "detected_format": "Windows PE", "architecture": "x86-64",
            "plan": {"route_name": "Windows PE to Android", "step_ids": ["static-analysis"]},
        }
        first = client.post("/v1/jobs", json=payload, headers={"Idempotency-Key": "test-job-key-001"})
        second = client.post("/v1/jobs", json=payload, headers={"Idempotency-Key": "test-job-key-001"})
        assert first.status_code == 202
        assert first.json()["state"] == "BLOCKED"
        assert first.json()["progress_percent"] == 0
        assert second.json()["job_id"] == first.json()["job_id"]
        events = client.get(f"/v1/jobs/{first.json()['job_id']}/events").json()["events"]
        assert events[0]["type"] == "JOB_BLOCKED"
    finally:
        teardown_client(client)


def test_users_cannot_read_each_others_jobs(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    try:
        with main.connect() as db:
            db.execute(
                "INSERT INTO uploads VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                ("upl_other", "other-user", "x.exe", 1, "0" * 64, "READY",
                 str(tmp_path / "other.blob"), main.iso(main.utcnow()), main.iso()),
            )
            db.execute(
                "INSERT INTO jobs VALUES (?, ?, ?, ?, 0, NULL, ?, ?, ?, ?, ?)",
                ("job_other", "other-user", "upl_other", "BLOCKED", "{}", "other-key",
                 main.iso(), main.iso(), "private"),
            )
        response = client.get("/v1/jobs/job_other")
        assert response.status_code == 404
    finally:
        teardown_client(client)
