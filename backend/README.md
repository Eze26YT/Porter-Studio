# Porter Studio backend (API milestone 0.1)

This is the first executable API foundation. It provides OIDC JWT authentication, private local upload storage, streamed upload with size and SHA-256 verification, SQLite persistence, idempotent job creation, owner-scoped status/events, and cancellation.

**It does not run porting engines.** Jobs are deliberately created as `BLOCKED` until a separate isolated runner and durable queue are implemented. Artifact download returns an explicit unavailable response. There is no fake progress and no claim that an APK was produced.

## Run locally

Requires Python 3.12.

```sh
cd backend
python -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
# Edit .env with real OIDC issuer, audience and JWKS URL.
set -a && . ./.env && set +a
uvicorn app.main:app --host 127.0.0.1 --port 8080
```

The `/health` endpoint is public. All `/v1/*` endpoints require a valid RS256/ES256 access token from the configured identity provider. Configure HTTPS at the deployment ingress. Never commit real secrets or expose the private data directory.

## Upload flow

1. `POST /v1/uploads` with `file_name`, `content_length`, and expected `sha256`.
2. `PUT /v1/uploads/{upload_id}/content` with the raw file bytes and the same bearer token. The server streams to a temporary file, enforces the byte limit, verifies size and SHA-256, then atomically moves it into private storage.
3. `POST /v1/jobs` with `Idempotency-Key`, upload ID, matching SHA-256 and a bounded allowlisted plan. The job is persisted as `BLOCKED` until a runner is configured.
4. Poll `GET /v1/jobs/{job_id}`, read `/events?after=0`, or cancel with `POST /v1/jobs/{job_id}/cancel`.

The API currently uses local private disk and SQLite for development. Production deployment must replace these with private object storage and managed PostgreSQL, add a durable queue, rate limits, operational monitoring, backup/retention policies, and a separately isolated runner fleet before accepting public uploads.

## Security notes

- OIDC issuer, audience, and JWKS URL are mandatory; no development bypass token exists.
- User ownership is checked for uploads, jobs, events, and cancellation.
- The API never launches uploaded files or invokes shell commands.
- The client plan is constrained to server allowlisted step IDs.
- The Docker image runs as an unprivileged user.
- Do not put provider credentials, signing keys, or GitHub tokens in the APK or repository.
