# Porter Studio remote porting API contract

**Status:** design contract; no production endpoint is deployed yet.

This API is the boundary between the Android app and the remote engine fleet. The Android APK must never contain a GitHub personal access token, cloud-provider secret, signing key, or privileged runner credential.

## Architecture

1. Android analyzes the selected file locally and creates a PortingPlan.
2. The app authenticates as the user with a short-lived user access token.
3. The API creates a temporary upload slot. The app streams the original file to object storage using the short-lived upload URL.
4. The app submits a job referencing the uploaded object, its SHA-256, the detected format, architecture, target ABI, and planner version.
5. A durable queue assigns the job to an isolated runner image. The runner pulls only the engines required by the plan.
6. The runner sends signed, ordered step events and heartbeats. The API persists job state and exposes it to the app.
7. After build and validation, the API stores the APK and report and issues a short-lived download URL.

The API service, object storage, queue, and engine runners are separate components. A serverless API must not attempt to execute Ghidra, Wine, QEMU, or compiler workloads inside a request handler.

## Endpoints

All endpoints use HTTPS and Authorization: Bearer <short-lived-user-access-token>. User tokens are validated by the API; they are not runner credentials.

### 1. Create upload slot

POST /v1/uploads

Request:
```json
{
  "file_name": "game.exe",
  "content_length": 73400320,
  "sha256": "hex-encoded-sha256"
}
```

Response: 201 Created
```json
{
  "upload_id": "upl_opaque_id",
  "upload_url": "short-lived-signed-object-storage-url",
  "expires_at": "2026-11-30T18:00:00Z",
  "max_bytes": 1073741824
}
```

The upload URL is temporary, scoped to one object, and write-only. The client streams the file; it must not load multi-gigabyte files fully into RAM.

### 2. Upload bytes

PUT {upload_url}

Body: raw file bytes. The object store verifies the signature, expiry, and maximum object size. The app verifies the local SHA-256 before job submission.

### 3. Submit porting job

POST /v1/jobs

Headers: Idempotency-Key: <random-per-submission-key>

Request:
```json
{
  "upload_id": "upl_opaque_id",
  "file_name": "game.exe",
  "sha256": "hex-encoded-sha256",
  "detected_format": "Windows PE",
  "architecture": "x86-64",
  "target": "Android ARM64",
  "plan_version": 1,
  "plan": {
    "route_name": "Windows PE to Android",
    "step_ids": ["deep-inspection", "compatibility-runtime", "android-package"]
  }
}
```

Response: 202 Accepted
```json
{
  "job_id": "job_opaque_id",
  "state": "QUEUED",
  "status_url": "/v1/jobs/job_opaque_id",
  "events_url": "/v1/jobs/job_opaque_id/events"
}
```

The API revalidates file size, hash, user ownership, allowed format, and plan. A client-supplied plan is a hint, never permission to run arbitrary shell commands or arbitrary container images.

### 4. Read job status

GET /v1/jobs/{job_id}

Response:
```json
{
  "job_id": "job_opaque_id",
  "state": "RUNNING",
  "progress_percent": 25,
  "current_step": "static-analysis",
  "steps": [
    {"id": "deep-inspection", "state": "COMPLETED", "weight": 1},
    {"id": "static-analysis", "state": "RUNNING", "weight": 2},
    {"id": "android-package", "state": "PENDING", "weight": 1}
  ],
  "updated_at": "2026-11-30T17:30:00Z",
  "message": "Analizando dependencias"
}
```

Progress is computed server-side from the immutable plan weights and runner-confirmed terminal step states. It must never advance because a timer elapsed. Failed, blocked, or waiting steps are not counted as completed. If the runner stops reporting heartbeats, the API marks the job stale/paused and exposes that state.

### 5. Read ordered events

GET /v1/jobs/{job_id}/events?after={event_id}

Returns ordered state transitions, step updates, diagnostics, and sanitized logs. Events are scoped to the authenticated owner.

### 6. Download result

GET /v1/jobs/{job_id}/artifact

Only a completed job with a validated artifact can return a short-lived download URL. The response includes the artifact SHA-256, size, package identifier, validation summary, and expiry.

### 7. Cancel job

POST /v1/jobs/{job_id}/cancel

Cancellation is idempotent. The runner must stop safely, clean its temporary workspace, and report CANCELLED. A completed artifact is never overwritten by a cancelled retry.

## Job states

QUEUED → UPLOADING → ANALYZING → PLANNING → RUNNING → BUILDING → TESTING → COMPLETED

Terminal or exceptional states: NEEDS_INPUT, BLOCKED, FAILED, CANCELLED, and PAUSED.

A job may enter NEEDS_INPUT when a license, missing source code, user decision, or platform-specific resource is required. It must not silently substitute a different engine.

## Runner security

- Each job runs in a fresh, isolated workspace/container with CPU, RAM, disk, and time limits.
- Never execute uploaded binaries on the API server.
- Do not run untrusted project build scripts with privileged credentials.
- Use least-privilege, short-lived runner credentials; never expose them to the APK or project build.
- Validate archive paths and expansion limits to prevent traversal and decompression bombs.
- Treat binaries, source archives, URLs, logs, and metadata as untrusted input.
- Restrict network egress and prevent access to cloud metadata endpoints.
- Do not bypass DRM, anti-cheat, access controls, or software licensing.
- Sign release APKs in a protected signing service; never place the private signing key in the repository or build logs.

## Android background behavior

The app should enqueue a persistent WorkManager task after the user presses PORTEAR. WorkManager performs the upload and polls the status endpoint with bounded backoff, stores the job ID locally, and posts a notification. The app can be closed and reopened without losing the job reference. Large uploads must be streamed and resumable where the object-storage provider supports multipart uploads.

## Not implemented by this document

This contract does not deploy an API, authenticate users, upload files, provision runners, install the requested engines, or produce APKs. Those capabilities become real only after the backend, object storage, queue, runner images, and Android client are implemented, deployed, and tested end to end.
