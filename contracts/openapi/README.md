# REST contracts (OpenAPI 3.1)

One file per service, written from the implemented controllers (no generator). `x-permission`
on an operation is the permission the caller's access token must carry in `perms`.

| File | Service | Exposed | Callers | Since |
|---|---|---|---|---|
| [identity-service.yaml](identity-service.yaml) | Identity & Access | Public, `/api/v1/auth/**`, `/api/v1/access/**` (JWKS internal only) | Angular, every service (JWKS) | Phase 3 |
| [user-service.yaml](user-service.yaml) | User Profile | Public, `/api/v1/users/**` | Angular | Phase 3 |
| [document-service.yaml](document-service.yaml) | Document | Public, `/api/v1/documents/**` | Angular, seed script | Phase 4 |
| [assistant-service.yaml](assistant-service.yaml) | Assistant | Public, `/api/v1/assistant/**` | Angular | Phase 6 |
| [notification-service.yaml](notification-service.yaml) | Notification | Public, `/api/v1/notifications/**` | Angular | Phase 7 |
| [audit-service.yaml](audit-service.yaml) | Audit | Public, `/api/v1/audit/**` | Angular (admin) | Phase 7 |
| [reporting-service.yaml](reporting-service.yaml) | Reporting | Public, `/api/v1/reports/**` | Angular (dashboard) | Phase 9 |
| [request-service.yaml](request-service.yaml) | Request | Public, `/api/v1/requests/**` | Angular | Phase 8 |
| [ai-service.yaml](ai-service.yaml) | AI Service (Python) | **Internal only**, `/internal/v1/**` (retrieve: Phase 5, answers: Phase 6) | Assistant Service | Phase 5 |
| [common.yaml](common.yaml) | Shared schemas | | | |

Public paths are reached through Nginx (`http://<host>/api/...`) and the API Gateway (README §5
"Gateway routing"). The AI Service is never routed by Nginx or the gateway.

## Rules

- **Version in the path** (`/v1/`). A breaking change (removed or renamed field, new required
  field, changed meaning) gets a new path version, served alongside the old one until every
  caller has moved. Adding an optional field is compatible.
- **Tolerant reader:** callers ignore unknown response fields.
- **Errors** use the platform's uniform body ([common.yaml](common.yaml) `ErrorResponse`:
  `timestamp, status, error, message, path, requestId, fieldErrors?`), the same as the API Gateway.
- **Contract first:** a change starts here, then the service and its callers.
- Viewing: any OpenAPI 3.1 viewer, e.g. `docker run --rm -p 127.0.0.1:8081:8080 -e SWAGGER_JSON=/c/document-service.yaml -v "$PWD/contracts/openapi:/c" swaggerapi/swagger-ui`.
