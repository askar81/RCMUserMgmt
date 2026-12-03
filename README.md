# RCM User Management

Identity, access-control (RBAC), and audit for the RCM suite: three Spring Boot
services behind a Spring Cloud Gateway (`user/microservices`), plus a React
admin UI (`user/frontend`). The top-level `user/` Spring Boot app is the old
monolith, kept only for rollback — the microservices stack is what's live.

```
RCMUserMgmt/
└── user/
    ├── microservices/   # api-gateway, identity-service, access-service, audit-service
    ├── frontend/        # React + Vite + TS admin UI
    └── src/              # legacy monolith (rollback only, not run day-to-day)
```

## Prerequisites

- Docker + Docker Compose
- Java 25 and Maven (or just use the included `mvnw`)
- Node.js 18+ and npm (for the frontend)

## 1. Start the backend

```bash
cd user/microservices
cp .env.example .env
```

Open `.env` and replace every `change-me` value — `RCM_INTERNAL_TOKEN`,
`POSTGRES_PASSWORD`, `IDENTITY_DB_PASSWORD`, `ACCESS_DB_PASSWORD`,
`AUDIT_DB_PASSWORD`. `RCM_ACCESS_API_KEY` must match whatever RCM Charge is
configured to send as `X-API-Key`. `.env` is git-ignored; never commit it.

```bash
docker compose up -d --build
docker compose ps        # wait until every service shows "healthy"
```

The gateway is the only published port: **http://localhost:8082**.

On first start, each service imports from `LEGACY_DATA_DIR/access-store.json`
(default `./import`) if its database is empty; otherwise it seeds demo data.
See [`user/microservices/README.md`](user/microservices/README.md) for the
full architecture, routing table, and how RCM Rules/RCM Charge fit in.

## 2. Start the frontend

```bash
cd user/frontend
npm install
npm run dev       # http://localhost:5173, proxies /api to http://localhost:8082
```

See [`user/frontend/README.md`](user/frontend/README.md) for details
(password rules, client-list fallback behavior, build/lint commands).

## Running the backend tests

```bash
cd user/microservices
docker run --rm -v "$PWD:/app" -v rcm-m2:/root/.m2 -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /app maven:3.9-eclipse-temurin-25 mvn -B test
```

Service tests run against a real Postgres via Testcontainers; gateway tests
run against stubbed services.

## Notes

- Spring Boot `4.2.0-SNAPSHOT` / Spring Cloud `2026.0.0-SNAPSHOT` — pin both to
  stable releases before production.
- There's no real sign-in on the admin UI yet; it just chooses which user to
  act as. See "Who may change things" in the microservices README.
