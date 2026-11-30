# Porter Studio — Deployment checklist (prototype)

This is **not a production-ready public deployment**. The API and runner are an early prototype; deploy only on a private test host and with test files you own or are authorized to analyze.

## Components

- Android app: HTTPS API URL + short-lived OIDC access token.
- API: FastAPI, owner-scoped records, upload streaming, SQLite.
- Runner: separate process on a Linux host with Docker Engine; polls the same SQLite database and launches the pinned Ghidra worker image.
- Storage: API and runner must share the same persistent private data directory for this SQLite prototype.

Do **not** mount the Docker socket in the API container. The runner requires Docker access; keep it on a separate host/account and firewall it.

## Required configuration

Set these environment variables for the API and runner (the API needs the OIDC values):

- `JWT_ISSUER`: exact issuer URL from your identity provider.
- `JWT_AUDIENCE`: audience expected by your API.
- `JWT_JWKS_URL`: provider's HTTPS JWKS endpoint.
- `PORTER_DATA_DIR`: persistent private directory shared by API and runner.
- `PORTER_DATABASE_PATH`: SQLite file within that shared directory.
- Optional: `PORTER_MAX_UPLOAD_BYTES` (default 1 GiB), `PORTER_GHIDRA_TIMEOUT_SECONDS` (default 1200), `PORTER_RUNNER_POLL_SECONDS` (default 3), `PORTER_GHIDRA_IMAGE` (default pinned image tag).

Never commit credentials, bearer tokens, OIDC secrets, uploaded programs, or reports.

## Before exposing an endpoint

1. Use a supported OIDC provider and validate issuer, audience, signing algorithm, expiration and subject.
2. Put the API behind a TLS reverse proxy; do not expose plain HTTP publicly.
3. Restrict firewall access; do not expose Docker daemon TCP.
4. Create separate unprivileged accounts for API and runner. Restrict permissions on uploads, database and reports.
5. Keep API and runner data on persistent storage with backups and disk quotas.
6. Configure rate limits, request/body timeouts, logging redaction, monitoring, and cleanup of expired upload slots/files.
7. Test authentication failures and cross-user isolation, upload size limits, hash mismatch rejection, cancellation races, worker timeout and crash recovery.
8. Review dependencies and image provenance. Rebuild pinned worker images only through CI and inspect updates.
9. Use only harmless, authorized test fixtures. The runner must remain isolated from network access and from host secrets.
10. Do not claim a port or APK was produced. Ghidra currently creates a static-analysis report only; successful jobs finish in `NEEDS_INPUT`.

## Current Android connection

In the app, open the Backend configuration and enter the deployed HTTPS base URL and a valid short-lived Bearer access token. The health endpoint only checks that the API responds; it does **not** validate the token. A protected upload/job request is the authentication test.

No deployment URL or credentials are included in this repository. The app has not yet been tested end-to-end against a live server.
