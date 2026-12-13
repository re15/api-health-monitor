# Architecture notes

## Check lifecycle

```mermaid
sequenceDiagram
    participant S as CheckDispatcher (every 5s)
    participant DB as PostgreSQL
    participant W as Worker thread
    participant H as HttpChecker
    participant A as AlertService (async)

    S->>DB: UPDATE … next_check_at = now()+interval<br/>WHERE id IN (… FOR UPDATE SKIP LOCKED) RETURNING id
    DB-->>S: due monitor ids
    S->>W: submit(id) (bounded pool)
    W->>DB: read target (short tx)
    W->>H: HTTP call: no transaction open, SSRF-checked, no redirects
    H-->>W: outcome (status, latency, error, SSL expiry)
    W->>DB: tx: lock monitor row, insert result,<br/>update status, open/extend/resolve incident
    W->>A: alert (only after commit)
```

## State machine

| Current status | Check result | Failures ≥ threshold? | Transition | Side effects |
|---|---|---|---|---|
| UP / PENDING | success | – | NONE | status → UP |
| UP / PENDING | failure | no | NONE | failures + 1 |
| UP / PENDING | failure | yes | WENT_DOWN | status → DOWN, open incident, DOWN alert |
| DOWN | failure | – | STILL_DOWN | incident.failed_checks + 1 |
| DOWN | success | – | RECOVERED | status → UP, resolve incident, RECOVERED alert |
| PAUSED | any | – | – | result stored, no state change |

Editing a monitor's target (URL, method, assertions), or pausing it, closes any open incident and resets the state. Old results described a different check.

## Data model

```mermaid
erDiagram
    USERS ||--o{ MONITORS : owns
    MONITORS ||--o{ CHECK_RESULTS : has
    MONITORS ||--o{ INCIDENTS : has
    USERS {
        bigint id PK
        varchar email UK
        varchar status_slug UK
    }
    MONITORS {
        bigint id PK
        bigint owner_id FK
        varchar url
        int interval_seconds
        int failure_threshold
        varchar status
        int consecutive_failures
        timestamptz next_check_at
        timestamptz ssl_expires_at
    }
    CHECK_RESULTS {
        bigint id PK
        bigint monitor_id FK
        timestamptz checked_at
        boolean success
        int status_code
        int latency_ms
    }
    INCIDENTS {
        bigint id PK
        bigint monitor_id FK
        timestamptz started_at
        timestamptz resolved_at
        varchar cause
    }
```

Indexes: `check_results (monitor_id, checked_at DESC)` for charts and logs; `monitors (next_check_at) WHERE enabled` for the dispatcher; a partial unique index `incidents (monitor_id) WHERE resolved_at IS NULL` enforces one open incident per monitor.

## SSRF rules

A URL is rejected unless its scheme is http/https, it carries no credentials, and **every** address its host resolves to is public. The blocked ranges are: loopback, `0.0.0.0/8`, RFC 1918, link-local (including `169.254.169.254` cloud metadata), CGNAT `100.64.0.0/10`, benchmarking `198.18.0.0/15`, multicast/reserved, and IPv6 loopback/link-local/ULA `fc00::/7`. Checks re-validate the host each run (DNS can change) and never follow redirects.
