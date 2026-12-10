# Angular application (Phase 9)

The web client of the platform: every user-facing screen, in French. Angular 21 (standalone
components, signals, zoneless), Angular Material 21 (Material 3 theme). It talks only to `/api/**`
on its own origin; Nginx serves it and forwards the API to the gateway (README §5).

## Run

**In Docker (normal):** the `nginx` image is built from this folder (`Dockerfile`: Node builds,
Nginx serves). `docker compose up -d --build` from the repository root, then <http://localhost>.

**While developing (live reload):** with the platform running in Docker,

```bash
cd frontend/angular-app
npm ci
npm start            # http://localhost:4200, /api forwarded to FRONTEND_DEV_API_TARGET (.env)
```

Needs Node.js ^20.19, ^22.12 or ≥ 24. The dev proxy target is read from `FRONTEND_DEV_API_TARGET`
in the environment or in the repository's `.env` (`proxy.conf.mjs`); nothing is hard-coded.

## Test

```bash
npx ng test --watch=false     # unit tests (Vitest): auth, interceptor, guards, errors, form rules
npx ng build                  # production build (also checks templates strictly)
node --experimental-websocket ../../scripts/e2e-frontend.mjs   # real browser, see below
```

`scripts/e2e-frontend.mjs` drives headless Firefox over WebDriver BiDi (no npm package). Without
`E2E_ADMIN_PASSWORD` it checks the public pages; with it, the whole request workflow across three
users (see docs/phase-9-frontend.md).

## Layout

```text
src/app/
  core/            models (from contracts/openapi), API clients (api.ts), auth (session, interceptor,
                   guards), French labels, error messages, reference data cache
  layout/          shell: toolbar, permission-filtered menu, notification bell
  shared/          status chips, confirm / prompt dialogs, file picker, person pipe
  pages/
    auth/          login, activate + reset password (links in the emails), forgot password
    home/          shortcuts per role, recent requests and notifications
    assistant/     conversations, questions, answers with cited sources
    documents/     list, upload, detail (metadata, access, versions, re-indexing)
    requests/      list (mine / assigned / department or all), new request, detail (workflow,
                   assignment, comments with internal notes, attachments, history)
    notifications/ list, mark read, preferences
    profile/       profile, phone, password change
    admin/         dashboard, users (+ roles of an account), roles, request types, document
                   categories, audit log
```

## Rules the client follows

- **Permissions, never role names**, decide what is shown (token claim `perms`; departments from
  `scopes.department`). This only hides screens: every service checks again (README §8).
- **Session:** access token + refresh token in `localStorage` (a reload or a new tab stays signed
  in). Refresh tokens rotate and a reused one revokes the session, so refreshes are serialized
  across tabs (Web Locks API) and a tab adopts a pair another tab already obtained. A 401 triggers
  one refresh and one replay; a refused refresh signs out.
- **Errors:** the services answer in English; `core/errors.ts` translates known messages and falls
  back to a French message per HTTP status.
- **Content Security Policy** (Nginx): only own-origin scripts, fonts and API calls. Fonts and icons
  are bundled (`@fontsource/roboto`, `material-icons`), no CDN. Critical CSS inlining is off
  because it needs an inline `onload` handler that the policy blocks.
