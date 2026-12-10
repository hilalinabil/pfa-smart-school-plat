# Phase 9: Angular application

Branch `feature/phase-9-frontend`. README §12 phase 9 = "Angular application and reporting": this
part delivers the **Angular application**. The **Reporting Service** (read models for statistics,
README §4.6) is not built yet: the admin dashboard computes its counts from the existing services'
list APIs until then.

## What a user can do

| Who (permissions) | Screens |
|---|---|
| Everyone signed in | Home, notifications (bell, list, preferences), profile (phone, password) |
| Not signed in | Sign-in, forgot password, activation and reset pages (the links in the emails: `ACTIVATION_LINK_BASE_URL`, `PASSWORD_RESET_LINK_BASE_URL`) |
| `assistant:use` | Assistant: conversations, questions with category filter, answers with numbered sources and excerpts, rename and delete |
| `document:read:*` | Documents: search and filters, download any version |
| `document:upload`, `:update`, `:delete`, `:manage-access` | Upload, edit metadata, new version, retry failed indexing, visibility and department, delete; categories page |
| `request:create` | New request (type cards, attachments, required-file rule), my requests, answer "information requested" |
| `request:read:assigned`, `:department`, `:all`, `request:process`, `request:assign` | Request queues, status actions (with reason dialogs), assignment (staff list from request-service), internal notes, history |
| `user:read:all`, `user:create`, `user:update:all`, `role:assign`, `account:manage` | Users: search, create (sends the activation email), edit profile, roles of an account (with department scope), deactivate, reactivate, resend activation link |
| `role:read`, `role:manage` | Roles and their permissions |
| `platform:configure` | Request types |
| `audit:read:*` | Audit log with filters and event details |

The menu, buttons and routes follow the token's permissions; a route outside them shows "Accès
refusé". Request detail pages use the `actions` block returned by request-service (allowed status
moves, comment, internal comment, assign, add file), so the client never re-implements the
workflow rules.

## How it is built and served

```text
browser ──▶ Nginx (image built from frontend/angular-app/Dockerfile)
              ├── /            Angular files (index.html never cached, hashed files cached 1 year)
              └── /api/**  ──▶ API Gateway ──▶ services
```

- `frontend/angular-app/Dockerfile`: `node:22-alpine` runs `npm ci` and `ng build`, then
  `nginx:1.30.7-alpine` serves `dist/angular-app/browser`. `infrastructure/nginx/nginx.conf` stays
  mounted by compose (the placeholder page `infrastructure/nginx/html/` was removed).
- `nginx.conf` adds a Content Security Policy, `X-Frame-Options: DENY`, `nosniff`,
  `Referrer-Policy` and the cache rules above.
- Development: `npm start` (port 4200) with `/api` forwarded to `FRONTEND_DEV_API_TARGET` (`.env`).

## Technical choices

| Choice | Why |
|---|---|
| Angular 21 (not 22+) | Runs on the Node 20.19 of the development machine; LTS. `ng update` when Node ≥ 22 everywhere. |
| Standalone components, signals, zoneless | Angular's current default; no NgModules. |
| Angular Material 3, French only | User's choice; emails and data are already French. |
| Types written from `contracts/openapi` (`core/models.ts`) | Same rule as the services: the contracts are the source of truth. |
| Tokens in `localStorage`, refresh serialized with Web Locks | The identity service returns tokens in JSON (no cookie). Reuse detection would otherwise sign out a user who reloads two tabs at once. |
| Error translation table | Services keep English messages; the user sees French. |
| No chart library | The dashboard's one breakdown is a plain CSS bar list (one hue, values written out). |

## Tests

| Test | Result (2026-12-10) |
|---|---|
| Unit tests `npx ng test --watch=false` (Vitest): token claims, interceptor (bearer, refresh on 401, refresh before expiry, sign-out), guards, error translation, labels, user form rules | 15/15 |
| Production build `npx ng build` | no warnings |
| `scripts/e2e-frontend.mjs`, public pages (headless Firefox through Nginx): redirect to sign-in with return URL, fonts from own origin, French errors, forgot password, activation and reset links, security headers | 8/8 |
| `scripts/e2e-frontend.mjs`, full workflow (`E2E_ADMIN_PASSWORD`): activation of two accounts in the browser, student submits, manager assigns / reviews / asks for information / internal note, student sees bell + banner and answers, manager approves, history, refused admin page, assistant answer with sources, admin pages | 38/38 |

Bugs found by the browser test and fixed:
- a signed-out visitor opening a protected page came back to "Accès refusé" after signing in
  (`canMatch` permission guards run before the shell's sign-in guard);
- the dashboard's "Non assignées" tile also counted closed and cancelled requests.

The sign-in calls go through Nginx's rate limit (10/min per address); the browser test waits and
retries when the page reports it, as a user would.

## Not done yet

- Reporting Service (statistics read models) and dashboards built on it.
- Mobile layout of the assistant hides the conversation list (only the current conversation).
