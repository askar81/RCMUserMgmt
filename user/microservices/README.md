# RCM User Management — microservices

The RCM User Management backend split into three Spring Boot services behind a Spring Cloud Gateway. The
React admin app (`../frontend`) and RCM Charge use the same URLs as before; only the gateway is published.

```
                      ┌────────────── api-gateway :8082 (only published port) ───────────────┐
 React app / Charge ─►│ X-API-Key check on /api/access/** · X-User-Id → actor headers ·       │
                      │ strips caller-supplied trusted headers · adds the internal token      │
                      └──────┬──────────────────────┬────────────────────────┬────────────────┘
                             ▼                      ▼                        ▼
                   identity-service ─────► access-service             audit-service
                   users, passwords,        roles, permission          activity log
                   sign-in + lockout,       catalog, matrix
                   client access
                        │  outbox ─────────────────┼──── outbox ────────────► /internal/events
                        ▼                          ▼                         ▼
                   Postgres: identity         Postgres: access          Postgres: audit
```

| Service | Owns | Public routes (via gateway) | Internal routes |
|---|---|---|---|
| **api-gateway** | routing, edge checks | everything below | — |
| **identity-service** | users, password hashes, lockout, client access | `/api/users/**`, `/api/departments`, `/api/clients`, `/api/reset`, `/api/access/**` | `GET /internal/actors/{id}` |
| **access-service** | roles, permission catalog, role–permission matrix | `/api/roles/**`, `/api/permissions` | `GET /internal/roles`, `POST /internal/reset` |
| **audit-service** | activity log | `/api/activity` | `POST /internal/events`, `POST /internal/reset` |

`/internal/**` is never routed by the gateway.

The gateway also fronts **RCM Rules**, the database-backed Drools service in `D:\Projects\RCMRules\drools`. RCM Rules runs as its own application on the host's port 8081, at `RULES_URL` (default `http://host.docker.internal:8081`).

| Route | Goes to | Notes |
|---|---|---|
| `POST /api/evaluate/person/{id}?asOf=&client=` | RCM Rules | How RCM Charge checks business rules. Retried up to 2 times on 503/502 while RCM Rules starts; 2 s connect timeout, 10 s response timeout. |
| `POST /api/evaluate`, `/api/rules/**` | RCM Rules | Evaluation of posted data, and the rules API. 30 s response timeout. |

- RCM Rules signs callers in itself (HTTP Basic or session, with RCM Charges users), so the gateway passes `Authorization` through.
- The gateway does **not** forward its internal token or `X-Actor-*` headers to RCM Rules, because those belong to this platform's services.
- The rules editor screen (`/index.html`, `/api/catalog`, …) stays on http://localhost:8081 and is not routed.

## How the pieces fit

- **Database per service.** One Postgres container holds three databases (`identity`, `access`, `audit`), each with its own login. Schemas are managed by Flyway.
- **No shared tables.** identity-service reads roles from access-service over HTTP on each use, so a permission change applies on the next request.
- **Audit outbox.** identity- and access-service write each audit event into their own `outbox_event` table, in the same transaction as the change. A relay delivers pending events to audit-service every 2 seconds, retrying until audit-service accepts them. Event IDs make delivery idempotent. Activity therefore appears about 2 seconds after a change, and is never lost if audit-service is down.
- **Trusted headers.** The gateway removes any `X-Actor-*` and `X-Internal-Token` headers a caller sends. It then resolves the UI's `X-User-Id` through identity-service into `X-Actor-Id/-Name/-Permissions/-All-Clients/-Clients`, and attaches the internal token. Services reject any request without the token.
- **Who may change things.**
  - Changes need an active actor: an unknown user gets 401 and an inactive user gets 403.
  - Reads don't need an actor, as before.
  - **This is still not real sign-in for the admin UI.** The UI chooses which user to act as.
- **Concurrency.** User changes take a Postgres advisory lock for the length of their transaction. This keeps "at least one active Admin" true across concurrent requests and multiple instances.
- **Lockout state is in Postgres.** Five failed sign-ins lock the username for 15 minutes, and every identity-service instance sees the same counts.

## Contracts kept from the monolith

- **For RCM Charge:**
  - `GET /api/access/users/{username}` and `POST /api/access/authenticate` keep the same responses, codes and `X-API-Key`.
  - Charge's `GET /api/access/clients` is still read for the client list, cached for 60 seconds.
- **Admin API:** the same paths and request bodies, with two changes:
  - Mutations return the changed user (or `204 No Content`) instead of the full state.
  - The UI loads `/api/users`, `/api/roles`, `/api/permissions`, `/api/departments` and `/api/activity` in parallel. The old combined `/api/state` is gone; the UI still falls back to it when it talks to the old monolith.

## Running

```bash
cp .env.example .env             # then set real secrets (a .env with generated values is created for this machine)
docker compose up -d --build     # gateway on http://localhost:8082
docker compose ps                # all services should be "healthy"
```

**Redeploying one service:** use `--no-deps`. For example:

```bash
docker compose up -d --build --no-deps api-gateway
```

Without `--no-deps`, Compose also rebuilds the services that one depends on. That gives them new images, so it restarts them too, and a startup slower than the health check allows leaves the gateway down. Startup can take several minutes on a memory-constrained Docker VM.

On first start, each service imports from `LEGACY_DATA_DIR/access-store.json` (the monolith's data file) if its database is empty:

- identity-service: users, including password hashes and client access
- access-service: roles
- audit-service: activity

Without that file, each service seeds the demo data. **Reset demo data** in the UI resets all three services.

## Building and testing

```bash
docker run --rm -v "$PWD:/app" -v rcm-m2:/root/.m2 -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /app maven:3.9-eclipse-temurin-25 mvn -B test
```

The service tests run against a real Postgres through Testcontainers. The gateway tests run against stub services.

## Versions and caveats

- **Versions:**
  - Spring Boot 4.2.0-SNAPSHOT, the same as RCM Charge and the rules service.
  - Spring Cloud 2026.0.0-SNAPSHOT, used only by the gateway. Spring Cloud's Boot-version check is disabled because no Spring Cloud release yet officially supports Boot 4.2. Pin both to releases before production.
- **Reset is not atomic.** "Reset demo data" resets access-service, then audit-service, then identity-service, each in its own transaction. A failure part-way leaves the earlier services reset.
- **The admin UI has no real sign-in yet.** See "Who may change things" above.
