# RCM Access Control — Frontend

React + TypeScript + Vite + Tailwind CSS v4 admin UI for user management and role-based access control (RBAC) in the RCM suite. All data comes through the **API gateway** of the microservices backend in `../microservices` (identity, access and audit services). See that folder's README for the architecture. Other RCM apps (e.g. RCM Charge) read each user's permissions through the same gateway.

## Running

The backend runs in Docker:

```bash
cd ../microservices
docker compose up -d --wait      # gateway on http://localhost:8082
docker compose ps                # all services "healthy"; docker compose stop / start afterwards
```

The previous single-service backend is the Spring Boot project in the parent directory (container `rcm-user-app`, now stopped). It's kept for rollback only. The UI still works against it, using the old `/api/state` call as a fallback.

Then start the UI:

```bash
npm install
npm run dev       # http://localhost:5173 (proxies /api to http://localhost:8082; override with VITE_API_TARGET)
npm run build     # type-check + production build
npm run lint
```

- **Client list:** clients come from RCM Charge (`GET {CHARGE_API_URL}/api/access/clients`, cached for 60 seconds).
- **Charge outage:** if RCM Charge can't be reached, the user form says so and accepts client codes typed by hand.
- **New users:** each new user must be given "All clients" or at least one client.
- **Users saved before client access existed** keep "All clients".
- **Passwords:**
  - Set from the user's edit dialog. The rules are at least 12 characters, at most 72 bytes, and the username can't appear in the password.
  - The data file stores only a BCrypt hash, in Spring Security's `{bcrypt}$2a$12$…` format. The API never returns it; it reports only `hasPassword` and `passwordChangedAt`.
  - Setting a password requires Edit Users. You can't set the password of someone with permissions or clients you don't have.

Data lives in Postgres, one database per service; see `../microservices/README.md`. **Reset demo data** in the sidebar resets all three services to the demo seed.

## Access API for other RCM services

```
GET /api/access/users/{username}        X-API-Key: <RCM_ACCESS_API_KEY, dev default rcm-dev-access-key>
200 {"username":"admin","active":true,"roleId":"admin","roleName":"Admin User","permissions":["users.view", ...],
     "allClients":true,"clients":[]}
404 unknown user · 401 missing/invalid key
```

- Usernames are matched case-insensitively.
- Inactive users get `active: false`, an empty `permissions` list and no clients.
- **Client access:**
  - `allClients: true` grants every client, including ones added later.
  - Otherwise `clients` lists the RCM Charge client codes the user may access. An empty list means none.
  - RCM Charge filters its records by this.
- **Sign-in for other apps:** `POST /api/access/authenticate` with `X-API-Key` and `{"username","password"}`.
  - On success it returns 200 with the same body as above.
  - On failure it returns 401 with `{"message","code"}`, where the code is `invalid_credentials`, `no_password` or `inactive`.
  - After 5 failures for a username it returns 429 with code `locked` and a `Retry-After` header, and keeps the username locked for 15 minutes.
- From another container, call `http://host.docker.internal:8082`.

## Structure

```
src/
├── App.tsx                      # Providers, hash router, per-view permission gate
├── types.ts                     # Domain types (mirror the backend records)
├── lib/api.ts                   # Typed client for the admin API
├── data/permissions.ts          # Permission IDs used for UI gating, grouping helper
├── context/
│   ├── AppContext.tsx           # Server state, simulated signed-in user, can()
│   └── ToastContext.tsx         # Toast notifications
└── components/
    ├── layout/                  # AppLayout, Sidebar, Header (with user switcher), navigation
    ├── dashboard/               # Dashboard, StatCard, ActivityLog
    ├── users/                   # UserTable, UserForm, CreateUserPage, PermissionPreview
    ├── roles/                   # PermissionMatrix
    └── ui/                      # Modal, ConfirmDialog, Switch, RoleBadge, Avatar, ...
```

## Access control and its current limits

- The backend owns the permission catalog, roles, users and audit log. It enforces every rule:
  - Permission checks on each action.
  - You can't deactivate or delete yourself.
  - The last active Admin can't be demoted, deactivated or deleted.
  - The Admin role is locked.
  - Field validation and uniqueness checks.

  The UI repeats these checks only to give immediate feedback.
- **There is no real sign-in yet.** The header's user switcher selects who you act as, and the UI sends that user's ID in `X-User-Id`. The server checks that user's permissions but trusts the header. `GET /api/state` is unauthenticated. Put real authentication (e.g. OIDC) in front of this before it leaves a development machine.
