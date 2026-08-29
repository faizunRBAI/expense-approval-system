# API Documentation

The live, authoritative specification is served by the running application:

- **Swagger UI** — `http://<host>/swagger-ui.html`
- **OpenAPI 3 document** — `http://<host>/v3/api-docs`

This document is the narrative companion: authentication, permissions and worked
examples. The contract tests in `OpenApiContractTest` assert that the published
document matches the implementation, so the two cannot silently diverge.

## Authentication

Every endpoint except the public set requires a JWT bearer token.

```http
POST /api/v1/auth/login
Content-Type: application/json

{ "email": "employee@enterprise.test", "password": "Employee12345" }
```

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 3600,
  "email": "employee@enterprise.test",
  "role": "EMPLOYEE",
  "fullName": "Evan Employee"
}
```

Send it on every subsequent request:

```http
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...
```

Tokens are HS256-signed and valid for one hour. The signature, issuer and expiry
are all validated; a token failing any check yields `401`.

### Public endpoints

`GET /`, `GET /actuator/health`, `GET /actuator/info`, `GET /actuator/prometheus`,
`POST /api/v1/auth/login`, `GET /v3/api-docs`, `GET /swagger-ui/**`, static assets.

## Roles

| Role | Can do |
| --- | --- |
| `EMPLOYEE` | Manage own claims; view own dashboard |
| `MANAGER` | Everything an employee can, plus decide claims from direct reports |
| `FINANCE` | Decide finance-stage claims, view all claims, record reimbursement |
| `ADMIN` | All of the above, plus the user directory and audit trail |

## Endpoints

### Claims

| Method | Path | Roles | Description |
| --- | --- | --- | --- |
| `POST` | `/api/v1/claims` | all | Create a draft claim |
| `PUT` | `/api/v1/claims/{id}` | owner | Replace a draft claim's content |
| `POST` | `/api/v1/claims/{id}/submit` | owner | Submit for approval |
| `POST` | `/api/v1/claims/{id}/cancel` | owner, admin | Cancel a claim |
| `GET` | `/api/v1/claims/{id}` | owner, their manager, finance, admin | Track one claim |
| `GET` | `/api/v1/claims` | all | List own claims (`?status=`, `?page=`, `?size=`) |
| `GET` | `/api/v1/claims/all` | finance, admin | List every claim |

### Approvals

| Method | Path | Roles | Description |
| --- | --- | --- | --- |
| `GET` | `/api/v1/approvals/pending` | manager, finance, admin | Claims awaiting my decision |
| `POST` | `/api/v1/approvals/{claimId}/decision` | manager, finance, admin | Approve or reject the current stage |
| `POST` | `/api/v1/approvals/{claimId}/reimburse` | finance, admin | Record reimbursement |

### Dashboard and administration

| Method | Path | Roles | Description |
| --- | --- | --- | --- |
| `GET` | `/api/v1/dashboard/summary` | all | Role-scoped expense summary |
| `GET` | `/api/v1/admin/users` | admin | User directory |
| `GET` | `/api/v1/admin/claims/{claimId}/audit` | admin | Audit trail of a claim |

## Worked example: a full approval journey

```bash
BASE=http://<host>

# 1. Employee signs in
EMP=$(curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"employee@enterprise.test","password":"Employee12345"}' \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')

# 2. Creates a claim above the finance threshold
CLAIM=$(curl -s -X POST "$BASE/api/v1/claims" \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' -d '{
    "title": "Berlin client visit",
    "justification": "Quarterly account review",
    "currency": "USD",
    "items": [
      {"category":"TRAVEL","description":"Return flight","amount":820.00,"spentOn":"2026-08-20"},
      {"category":"ACCOMMODATION","description":"Two nights","amount":410.00,"spentOn":"2026-08-20"}
    ]
  }')
ID=$(echo "$CLAIM" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')

# 3. Submits it — the workflow builds a manager + finance chain (total 1230.00)
curl -s -X POST "$BASE/api/v1/claims/$ID/submit" -H "Authorization: Bearer $EMP"

# 4. Manager approves
MGR=$(curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"manager@enterprise.test","password":"Manager12345"}' \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
curl -s -X POST "$BASE/api/v1/approvals/$ID/decision" \
  -H "Authorization: Bearer $MGR" -H 'Content-Type: application/json' \
  -d '{"approve":true,"comment":"Approved — budgeted trip"}'

# 5. Finance approves and reimburses
FIN=$(curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"finance@enterprise.test","password":"Finance12345"}' \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
curl -s -X POST "$BASE/api/v1/approvals/$ID/decision" \
  -H "Authorization: Bearer $FIN" -H 'Content-Type: application/json' \
  -d '{"approve":true,"comment":"Budget confirmed"}'
curl -s -X POST "$BASE/api/v1/approvals/$ID/reimburse" -H "Authorization: Bearer $FIN"
```

## Status codes

| Code | Meaning in this API |
| --- | --- |
| `200` | Success |
| `201` | Claim created |
| `400` | Validation failure — response carries `fieldErrors` |
| `401` | Missing, malformed, expired or forged token; bad credentials |
| `403` | Authenticated but not permitted (wrong role, not your claim, wrong stage, self-approval) |
| `404` | No such claim or user |
| `409` | Illegal workflow transition (editing a submitted claim, deciding a terminal one) |

## Error format

```json
{
  "timestamp": "2026-08-29T10:15:30Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/v1/claims",
  "fieldErrors": {
    "items[0].amount": "amount must be greater than zero",
    "title": "must not be blank"
  }
}
```

Stack traces and exception class names are never included.

## Validation rules

| Field | Constraint |
| --- | --- |
| `title` | Required, ≤ 200 characters |
| `justification` | Optional, ≤ 2000 characters |
| `currency` | Three uppercase letters (ISO 4217) |
| `items` | 1–50 items required |
| `items[].category` | One of `TRAVEL`, `ACCOMMODATION`, `MEALS`, `EQUIPMENT`, `SOFTWARE`, `TRAINING`, `OTHER` |
| `items[].description` | Required, ≤ 255 characters |
| `items[].amount` | `> 0.00`, `≤ 1000000.00`, max 2 decimal places |
| `items[].spentOn` | Required, not in the future |
| `comment` | Optional, ≤ 1000 characters |

## Workflow rules enforced by the API

- Stage order is strict — a finance decision before the manager's returns `403`.
- A manager may only decide claims from their own direct reports.
- Nobody may approve their own claim, whatever their role.
- Only `DRAFT` claims are editable; `DRAFT` and `SUBMITTED` are cancellable.
- Terminal claims reject all further decisions with `409`.
- Claims below `FINANCE_THRESHOLD` (default `500.00`) complete at manager approval.
