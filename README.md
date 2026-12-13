# ⌁ API Health Monitor

![CI](https://github.com/re15/api-health-monitor/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)
![React](https://img.shields.io/badge/React-19-61DAFB)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791)

A self-hosted uptime monitor for HTTP APIs, similar in spirit to UptimeRobot or Better Stack. It runs scheduled checks with assertions, tracks latency and uptime (including p95), opens and closes incidents automatically, sends email and webhook alerts, and publishes a public status page.

**🔗 Live demo:** _add your deployed URL here_ · log in with **`demo@healthmonitor.dev` / `demo1234`** or click *Try the demo account*

![Dashboard](docs/screenshots/02-dashboard.png)

| Monitor detail: latency, p95, incidents, check log | Public status page |
|---|---|
| ![Monitor](docs/screenshots/03-monitor-detail.png) | ![Status page](docs/screenshots/07-status-page.png) |

---

## Features

- **HTTP checks** (GET / HEAD / POST) every 1 minute to 1 hour, with a timeout, an expected status code and a "response must contain" keyword
- **Incidents** open after *N* consecutive failures (configurable) and resolve automatically on recovery, with downtime duration
- **Alerts** by email (any SMTP server) and webhook. The webhook payload works with Slack and Discord as-is.
- **Statistics:** uptime %, average and **p95** latency for 24 h, 7 d or 30 d, a latency chart, a failed-checks chart and a paged check log
- **SSL certificate expiry** read from every HTTPS check, with a warning shown 3 weeks before expiry
- **Public status page** per account, with 30-day uptime bars and recent incidents. Monitored URLs and raw errors are never exposed.
- **Dashboard** with live sparklines of the last 30 checks, auto-refreshing
- Pause, resume, edit and "check now"
- Swagger UI for the whole API

## Engineering highlights

| Concern | How it's handled |
|---|---|
| **Scheduling that scales out** | A dispatcher runs every 5 s and *claims* due monitors with one `UPDATE … WHERE id IN (SELECT … FOR UPDATE SKIP LOCKED) RETURNING id`. Several app instances can run at once and never check the same monitor twice (covered by a test). |
| **Bounded concurrency** | Checks run on a fixed worker pool with a bounded queue and `CallerRunsPolicy` back-pressure, so a slow network can't exhaust threads or memory. |
| **Transactions done right** | The HTTP call (up to 30 s) happens **outside** any DB transaction. The result, the status change and the incident update then commit atomically under a row lock, and alerts are sent only **after** commit. |
| **Incident state machine** | `StatusTransition.evaluate()` is a pure function (UP/DOWN × success/failure × threshold), unit-tested exhaustively. A partial unique index guarantees **at most one open incident per monitor**. |
| **SSRF protection** | Users choose which URLs the server calls, so every host is resolved and **all** its addresses must be public. This blocks localhost, private ranges, link-local and cloud metadata (`169.254.169.254`), CGNAT and IPv6 ULA. Redirects are not followed, so a 302 can't bounce a check into a private network. Webhook URLs get the same check. |
| **Precise failure reasons** | Timeouts, refused connections, unexpected status, missing keyword, and expired, untrusted or mismatched SSL certificates are each reported in plain English. |
| **Analytics in SQL** | Uptime, `percentile_cont(0.95)`, `FILTER` aggregates, `date_bin` time buckets and window functions (`row_number() OVER`) for sparklines, so there's no N+1 and no per-row Java loops. |
| **Data retention** | A nightly job deletes raw checks older than 30 days (configurable). Indexes are on `(monitor_id, checked_at DESC)`. |
| **Security** | Stateless JWT, BCrypt, per-user ownership (404 for other users' monitors), and a per-user monitor quota and minimum interval. |
| **Charts** | One y-axis per chart, so failures get their own chart instead of a second axis. Status colours are reserved and always paired with an icon and label, and there's a check-log table for accessibility. |
| **Testing** | 41 tests: SSRF rules (parameterised), state machine, real HTTP checks against **MockWebServer** (timeouts, keyword, redirects, closed ports, HEAD), webhook payload, and **Testcontainers PostgreSQL** integration tests of the full incident lifecycle, scheduler claiming and the REST API. |

## Architecture

```mermaid
flowchart LR
    subgraph App[Spring Boot]
        D[CheckDispatcher<br/>@Scheduled every 5s] -->|claim due<br/>SKIP LOCKED| DB
        D --> W[Worker pool<br/>bounded queue]
        W --> R[CheckRunner]
        R --> H[HttpChecker<br/>JDK HttpClient + SSRF guard]
        R -->|tx: result + status + incident| DB
        R -->|after commit| A[AlertService<br/>@Async]
        API[REST controllers + JWT] --> S[Services / StatsRepository]
        S --> DB
        J[RetentionJob<br/>nightly] --> DB
    end
    H --> T[(Monitored APIs)]
    A --> M[SMTP email]
    A --> WH[Slack / Discord webhook]
    U[React dashboard] --> API
    P[Public status page] --> API
    DB[(PostgreSQL)]
```

See [docs/architecture.md](docs/architecture.md) for the check lifecycle, the state machine and the data model.

## Tech stack

**Backend:** Java 17 · Spring Boot 3.5 (Web, Data JPA, JDBC, Security / OAuth2 Resource Server, Validation, Mail, Actuator, Scheduling, Async) · JDK `HttpClient` · PostgreSQL · Flyway · springdoc-openapi
**Frontend:** React 19 · Vite · React Router · Recharts
**Testing:** JUnit 5 · Mockito · AssertJ · OkHttp MockWebServer · Testcontainers
**DevOps:** Docker · docker-compose · GitHub Actions · Render + Neon (free tiers)

## Run it locally

**Docker:** `docker compose up --build`, then open http://localhost:8091

**Without Docker** (Java 17, Node 20+, PostgreSQL 14+):

```bash
psql -d postgres -c "CREATE ROLE travel LOGIN PASSWORD 'travel';"   # skip if it exists
psql -d postgres -c "CREATE DATABASE health_monitor OWNER travel;"

cd backend && ./gradlew bootRun          # API + scheduler on http://localhost:8091
cd frontend && npm install && npm run dev  # UI on http://localhost:5174
```

The demo account monitors a few free public APIs, plus `expired.badssl.com` and a deliberately flaky `httpbin` endpoint so incidents show up. On first start it generates **3 days of synthetic history** so charts aren't empty. Live checks begin immediately.

### Configuration

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL | local `health_monitor` |
| `JWT_SECRET` | JWT signing key (≥ 32 chars) | dev-only value |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP for email alerts. Email is off when `MAIL_HOST` is empty | — |
| `ALERT_FROM_ADDRESS` | Sender address | `alerts@healthmonitor.local` |
| `MIN_CHECK_INTERVAL_SECONDS` | Fastest allowed interval | `60` |
| `CHECK_RETENTION_DAYS` | How long raw checks are kept | `30` |
| `ALLOW_PRIVATE_TARGETS` | Allow localhost / private URLs (**local testing only**) | `false` |
| `CHECK_SCHEDULER_ENABLED` | Run the scheduler in this instance | `true` |
| `DEMO_DATA_ENABLED` | Seed the demo account | `true` |

**Free email alerts:** with a Gmail account, create an [app password](https://myaccount.google.com/apppasswords) and set `MAIL_HOST=smtp.gmail.com`, `MAIL_USERNAME=you@gmail.com`, `MAIL_PASSWORD=<app password>`.

## Tests

```bash
cd backend
./gradlew test    # integration tests use Testcontainers when Docker is available
TEST_DB_URL=jdbc:postgresql://localhost:5432/health_monitor_test ./gradlew test   # or a local DB
```

## API overview (full docs at `/swagger-ui.html`)

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login` | Get a JWT |
| GET/POST | `/api/monitors` | List (with 24h stats and sparkline) / create |
| GET/PUT/DELETE | `/api/monitors/{id}` | Read / update / delete |
| POST | `/api/monitors/{id}/check` | Run a check now |
| POST | `/api/monitors/{id}/pause`, `/resume` | Pause / resume |
| GET | `/api/monitors/{id}/stats?range=24h\|7d\|30d` | Uptime, avg, p95, time series |
| GET | `/api/monitors/{id}/checks?page&size&failuresOnly` | Paged check log |
| GET | `/api/monitors/{id}/incidents`, `/api/incidents` | Incidents |
| GET | `/api/dashboard` | Counts by status, open incidents, 24h uptime |
| GET | `/api/public/status/{slug}` | Public status page data (no auth) |

## Deploying for free

Same steps as [Smart Travel Planner](https://github.com/re15/smart-travel-planner#deploy-for-free): Neon PostgreSQL plus Render using [`render.yaml`](render.yaml).

> ⚠️ Free Render instances **sleep after 15 minutes without traffic**, and a sleeping monitor can't run checks. For always-on monitoring, ping `/actuator/health` every 10 minutes from a free service such as [cron-job.org](https://cron-job.org). Note that this uses most of Render's 750 free instance-hours a month.

## Possible next steps

- Multi-region checks (run workers in several regions and require a quorum before declaring an outage)
- Maintenance windows, and alert escalation / repeat reminders
- TCP, DNS and keyword-absence check types

All demo history is synthetic. Monitored demo endpoints are free public services, checked at low frequency.
