# TalentFlow — Docker & CI/CD

Stack: **Angular UI (Nginx)** → proxies `/api/` → **Spring Boot API** → **PostgreSQL 16**.
Images are built by GitHub Actions on every push to `master`, pushed to **GHCR**, and deployed to a **VPS over SSH** with `docker compose pull && up -d`.

Layout expected at the project root (and on the VPS in `/opt/talentflow`):

```
talentflow/
├── docker-compose.yml        # local: builds from source
├── docker-compose.prod.yml   # VPS: pulls GHCR images
├── .env                      # copied from .env.example
├── talentflow-api/           # Dockerfile, .dockerignore, .github/workflows/backend-ci.yml
└── talentflow-ui/            # Dockerfile, .dockerignore, nginx.conf, .github/workflows/frontend-ci.yml
```

## 1. Run locally with Docker

```bash
cp .env.example .env
docker compose up -d --build
docker compose ps
```

- App: http://localhost:4200 (Nginx serves the UI and proxies `/api/` to the API)
- API directly: http://localhost:8080 (health: http://localhost:8080/actuator/health)
- The API runs with the `dev` profile locally, so the demo accounts are seeded (password `DEMO_PASSWORD`).
- Flyway applies migrations V1–V7 automatically on API startup.
- Stop: `docker compose down` (add `-v` to also delete the database volume).

## 2. One-time VPS setup

```bash
# Install Docker Engine + Compose plugin (Ubuntu/Debian)
curl -fsSL https://get.docker.com | sh

sudo mkdir -p /opt/talentflow && sudo chown "$USER" /opt/talentflow
# Copy docker-compose.prod.yml and .env (from .env.example) to /opt/talentflow
cd /opt/talentflow
nano .env      # set GHCR_OWNER, strong POSTGRES_PASSWORD, JWT_SECRET (>= 32 bytes: openssl rand -base64 48)
```

If the GHCR packages are **private** (default for new packages), log in once with a PAT that has `read:packages`:

```bash
echo "<GHCR_PAT>" | docker login ghcr.io -u <github-username> --password-stdin
```

(Alternatively make the two packages public under GitHub → Packages → Package settings.)

First start (after the first push to `master` has published the images):

```bash
docker compose -f docker-compose.prod.yml pull
docker compose -f docker-compose.prod.yml up -d
docker compose -f docker-compose.prod.yml ps
```

The app is then at `http://<VPS_IP>` (or `APP_PORT`). Postgres and the API are not exposed publicly.
The `prod` profile does not seed demo accounts; import the datasets through the app as usual.
Rollback: set `IMAGE_TAG=<commit-sha>` in `.env`, then `pull` and `up -d`.

## 3. GitHub repository secrets (add in BOTH talentflow-api and talentflow-ui)

Settings → Secrets and variables → Actions → New repository secret

| Secret | Required | Value |
|---|---|---|
| `VPS_HOST` | yes, to deploy | The VPS's **Tailscale IP** (`100.x.y.z`, from `tailscale ip -4` on the server or the Machines page of the Tailscale admin console). The public IP does not accept SSH. If unset, the deploy step is skipped and the workflow stays green. |
| `TS_AUTHKEY` | yes, to deploy | Tailscale auth key (admin console → Settings → Keys → Generate auth key, Reusable + Ephemeral). Lets the runner join the tailnet before SSH. Alternative: `TS_OAUTH_CLIENT_ID` + `TS_OAUTH_SECRET`. |
| `DEMO_PASSWORD` | API repo only, optional | Turns on the demo accounts and the login picker in production, with this shared password (not the dev default). The deploy writes it and `DEMO_ACCOUNTS_ENABLED=true` into the server's `.env`. Accounts already seeded keep their first password. |
| `ANTHROPIC_API_KEY` | API repo only, optional | Claude API key. The deploy writes it into the server's `.env` (chmod 600). If unset, the key already in `.env` is kept; with no key at all the assistant uses rule-based answers. |
| `VPS_USER` | yes, to deploy | SSH user (must be able to run `docker`, e.g. in the `docker` group) |
| `VPS_SSH_KEY` | yes, to deploy | Private SSH key (full PEM content) whose public key is in the VPS user's `~/.ssh/authorized_keys` |
| `VPS_PORT` | optional | SSH port, default `22` |
| `VPS_APP_DIR` | optional | Directory holding `docker-compose.prod.yml` and `.env`, default `/opt/talentflow` |
| `GHCR_PAT` | only if packages are private and `GITHUB_TOKEN` cannot pull | PAT with `read:packages`, used by the VPS to `docker login ghcr.io`. If unset, the workflow's `GITHUB_TOKEN` is used. |

Pushing images to GHCR needs no secret: the workflow uses the built-in `GITHUB_TOKEN` (`packages: write`).

## 4. Pipeline behaviour

| Event | Backend | Frontend |
|---|---|---|
| PR / push to `dev`, `develop`, `main`, `master` | Spotless check + `./mvnw test` on PostgreSQL 16 | `npm ci`, `npm test -- --watch=false`, `npm run build` |
| Push to `master` (after CI passes) | Build + push `ghcr.io/<owner>/talentflow-api:latest` and `:<sha>`, then SSH deploy `api` | Build + push `ghcr.io/<owner>/talentflow-ui:latest` and `:<sha>`, then SSH deploy `ui` |

Note: the production UI build calls the API at the relative URL `/api/v1` (`src/environments/environment.ts`), so it works behind Nginx on any host. `ng serve` still uses `environment.development.ts` → `http://localhost:8080/api/v1`.
