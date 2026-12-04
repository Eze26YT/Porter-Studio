# Porter Studio — VPS test deployment

**Prototype only.** This deployment uses SQLite and local disk. The runner accesses the Docker socket, which grants effectively host-administrator privileges. Use a dedicated, disposable Linux VPS with no other services or sensitive data. Do not expose it to arbitrary public uploads.

## Services

- FastAPI API: internal network only; not directly published.
- Caddy reverse proxy: automatic TLS via Let's Encrypt.
- Runner: separate service, polls shared SQLite, invokes pinned Ghidra worker.
- Private local storage shared between API/runner.

## Host prerequisites

Linux VPS, Docker Engine + Compose plugin, a domain/subdomain with DNS A/AAAA pointed at the VPS, TCP ports 80/443 accessible, SSH restricted to your IP, and an OIDC provider issuing access JWTs with issuer/audience/JWKS. Do not expose port 8080, Docker TCP, or storage folders.

## Setup

1. On the VPS clone the repository and use the feature branch:
   ```sh
   git clone https://github.com/Eze26YT/Porter-Studio.git
   cd Porter-Studio
   git checkout feature/porting-orchestrator-foundation
   ```
2. Create private host storage:
   ```sh
   sudo install -d -m 0700 /srv/porter/data /srv/porter-runner\n   sudo chown 10001:10001 /srv/porter/data
   ```
   Ensure the API UID 10001 can write private data. The runner also needs access to these directories and the Docker socket. Never use mode 777.
3. Copy and edit environment settings:
   ```sh
   cp backend/.env.deploy.example backend/.env
   nano backend/.env
   chmod 600 backend/.env
   ```
   Use your real domain/email and exact OIDC provider values. Placeholder values won't work. Do not commit the file.
4. Verify DNS: `dig +short YOUR_DOMAIN`. Allow inbound TCP 80 and 443 (and optionally UDP 443 for HTTP/3). Caddy requires outbound HTTPS to provision TLS.
5. Build the pinned Ghidra worker image from repo root:
   ```sh
   docker build -f backend/runner/ghidra/Dockerfile -t porter-ghidra-worker:12.2-pinned .
   ```
6. Start API, runner and proxy:
   ```sh
   cd backend
   docker compose --env-file .env -f compose.yaml up -d --build
   docker compose --env-file .env -f compose.yaml ps
   docker compose --env-file .env -f compose.yaml logs --tail=100
   ```
7. Test public health endpoint: `curl --fail https://YOUR_DOMAIN/health` should return JSON with status ok. This endpoint is unauthenticated and only checks liveness. Confirm authentication separately with a protected endpoint and a real short-lived test access token.
8. In Android, configure backend URL `https://YOUR_DOMAIN` and a short-lived bearer access token. Use a harmless test file you own. The token is session-only in the app.

## Logs and maintenance

- `docker compose ps`
- `docker compose logs -f api`
- `docker compose logs -f runner`
- `docker compose logs -f caddy`
- Stop: `docker compose down` (preserves data and Caddy volumes).
- Update only after reviewing changes/migrations: `git pull`, rebuild, then `docker compose up -d --build`.

## Security caveats

- Docker socket access by the runner is host-root equivalent; a runner exploit can compromise this VPS.
- Shared SQLite/local disk is a single-host prototype; do not scale replicas.
- Caddy TLS does not supply authentication. OIDC must be configured and tested.
- No rate limiting, per-user quotas, malware scanning, cleanup policy, automated backup, or production queue exists yet.
- Do not upload private or sensitive files. Only use authorized test files.
- Ghidra performs static analysis only. Successful analysis ends at NEEDS_INPUT; it does not create an APK.

## Tear down

`docker compose down` stops containers and preserves data. Data deletion is intentionally manual after backups and confirmation.
