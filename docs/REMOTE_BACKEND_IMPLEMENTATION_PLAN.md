# Remote backend implementation plan

**Status:** architecture decision; not deployed and not connected to the Android app.

## Decision

Use a provider-neutral container architecture for the first real backend:

- **API:** Python 3.12 + FastAPI. Handles identity validation, upload-slot creation, job submission, status/events, cancellation, and signed artifact URLs.
- **Database:** PostgreSQL. Stores users, uploads, jobs, immutable planned steps, ordered events, and artifact metadata.
- **Queue:** Redis-backed durable task queue (for example, Dramatiq or Celery). API requests enqueue work; they never run conversion tools inline.
- **Object storage:** S3-compatible private bucket for original uploads, temporary work products, logs, and validated APKs. Upload/download URLs are short-lived and scoped.
- **Runner:** separate Linux container/VM pool. One isolated workspace per job; toolchains are selected by a server-owned allowlist and runner image. The API container never executes uploaded files.

This is intentionally not tied to Cloudflare Workers: long-running native tools such as Ghidra, QEMU, Wine/Proton, Box86/Box64, compilers, and graphics tooling need a separate execution host. A serverless request handler is not an appropriate place to run them.

## Trust boundaries

1. Android receives a short-lived user token from an identity provider. The backend validates issuer, audience, signature, expiry, and subject. Do not use a shared secret embedded in the APK.
2. Every upload, job, event, cancellation, and artifact lookup is authorized against the authenticated user ID.
3. The client plan is advisory. The server rebuilds/validates the plan using an allowlisted route registry; client values never become shell commands, image names, paths, or URLs.
4. Runners receive a short-lived, job-scoped credential. It can access only that job's input and output locations.
5. Uploaded programs are untrusted. Runners have no privileged host mounts, no Docker socket, no cloud metadata access, restricted network egress, and strict CPU/RAM/disk/time limits.
6. APK signing keys stay in a separate protected signing service or secret store. They never enter the app, repository, runner logs, or ordinary job container.

## Job lifecycle

`QUEUED → ANALYZING → PLANNING → RUNNING → BUILDING → TESTING → COMPLETED`

Exceptional states: `NEEDS_INPUT`, `BLOCKED`, `FAILED`, `CANCELLED`, `PAUSED`.

A runner emits monotonically increasing event sequence numbers. The API rejects stale/out-of-order updates. Progress is calculated from server-owned step weights and runner-confirmed terminal states; elapsed time never increases progress. A job with no heartbeat becomes `PAUSED` or `FAILED` according to retry policy.

## First implementation milestones

1. API skeleton, OpenAPI contract, identity middleware, database migrations, and unit tests.
2. Private object-storage upload slots with streaming size/hash verification.
3. Durable queue, idempotent job creation, status/event polling, cancellation, and restart recovery.
4. One harmless diagnostic runner that inspects file metadata only (never launches the uploaded executable).
5. Android client integration using WorkManager, persistent job IDs, streaming upload, retry/backoff, and notifications.
6. Add individual engine adapters only after their licensing, host platform, isolation, and test requirements are documented.
7. Produce an APK only after a real build and validation pipeline succeeds.

## Deployment choice still required

Before deploying, choose a host for containers/VM runners and an object-storage/database provider. No provider account or credentials have been connected. Do not put cloud credentials or GitHub tokens in the Android app or commit them to this repository.

## Acceptance criteria

- An unauthenticated request cannot create, read, cancel, or download a job.
- One user cannot access another user's upload, job, events, or artifacts.
- Repeated submission with the same idempotency key returns the same job.
- A runner crash/restart does not lose the job or fabricate progress.
- A malicious archive cannot write outside its workspace or exhaust unbounded storage.
- No artifact download is available before validation succeeds.
- A test APK is installable and its SHA-256 matches the artifact metadata.
- Logs are sanitized and contain no bearer tokens, signed URLs, or secrets.

## Explicit non-goals

This architecture does not promise that every PC game/program can be ported. DRM, anti-cheat, proprietary APIs, unavailable source code, licenses, hardware-specific graphics, and missing dependencies can make a port impossible or require user input.
