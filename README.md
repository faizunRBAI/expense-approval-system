# Enterprise Expense Approval System

A production-grade expense management service: employees submit expense claims,
managers and finance approve them through a multi-stage workflow, and everyone
tracks status from a role-scoped dashboard.

Built with **Spring Boot 3 / Java 21**, backed by **PostgreSQL 16**, packaged as
a **Docker** image, provisioned with **Terraform**, bootstrapped with **Puppet**,
deployed with **Ansible**, and delivered by a **GitHub Actions** pipeline to **AWS EC2**.

---

## Capabilities

| Area | What it does |
| --- | --- |
| Authentication | Stateless JWT (HS256), BCrypt password hashing, token expiry and issuer validation |
| Authorization | Four roles — `EMPLOYEE`, `MANAGER`, `FINANCE`, `ADMIN` — enforced at the filter chain and per method |
| Claims | Create draft, edit, submit, cancel, track; multi-item claims with automatic totals |
| Workflow | Manager approval for every claim; finance approval added above a configurable threshold; strict stage ordering |
| Dashboard | Role-scoped summary — personal, team or organisation-wide totals, status breakdown, spend by category |
| API | REST with OpenAPI 3 / Swagger UI at `/swagger-ui.html` |
| Observability | `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/prometheus` |
| Audit | Immutable trail of every state change, queryable by admins |

### The approval workflow

```
DRAFT ──submit──> SUBMITTED ──manager approves──> MANAGER_APPROVED
  │                   │                                  │
  │                   │                          finance approves
  cancel            reject                               │
  │                   │                                  v
  v                   v                          FINANCE_APPROVED ──> REIMBURSED
CANCELLED         REJECTED
```

Claims below the finance threshold (default `500.00`) are fully approved once the
manager signs off. Claims at or above it require finance approval as a second stage.
Rules enforced by the engine:

- Stages are decided strictly in order — finance cannot pre-empt a manager.
- A manager may only decide claims belonging to their own direct reports.
- Nobody may approve their own claim, regardless of role.
- Terminal claims (`REIMBURSED`, `REJECTED`, `CANCELLED`) accept no further decisions.
- Only `DRAFT` claims are editable; `DRAFT` and `SUBMITTED` claims are cancellable.

---

## Architecture

A single EC2 host in the default VPC runs two containers on a private bridge
network. Nginx terminates public traffic on port 80 and proxies to the
application on loopback; PostgreSQL is never published to the host.

```
Internet ──> Elastic IP ──> Security Group (22/80/443) ──> EC2 (Ubuntu 22.04)
                                                             ├── nginx :80
                                                             ├── app   127.0.0.1:8080
                                                             └── postgres (internal only)
```

The diagram source of truth is [`.udap/architecture.d2`](.udap/architecture.d2)
(render it with `d2 .udap/architecture.d2 architecture.svg`).
See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the component breakdown and
the design rationale, and [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for the
deployment topology and pipeline walkthrough.

---

## Repository layout

```
├── src/main/java/com/enterprise/expense/
│   ├── api/            REST controllers, DTOs, exception handling
│   ├── domain/         JPA entities and the claim state machine
│   ├── repository/     Spring Data repositories (parameterised queries only)
│   ├── security/       JWT service, filter, security configuration
│   ├── service/        Claim lifecycle, approval workflow, dashboard, audit
│   ├── config/         OpenAPI, demo data seeding
│   └── web/            Server-rendered dashboard controller
├── src/main/resources/
│   ├── db/migration/   Flyway schema migrations
│   ├── templates/      Thymeleaf dashboard
│   └── static/         CSS and JavaScript
├── src/test/java/      Unit, integration, API, contract and security tests
├── infra/              Terraform: EC2, SG, EIP, IAM, key pair
├── puppet/             Masterless host bootstrap (packages, Docker, nginx, hardening)
├── ansible/            Application deployment (compose, .env, nginx vhost)
├── scripts/            Smoke tests, E2E tests, report renderer, release notes
├── tests/performance/  k6 load test
├── config/             Checkstyle, SpotBugs, OWASP suppressions
└── .udap/              Architecture source, pipeline spec, working notes
```

---

## Running locally

**Prerequisites:** Java 21, Maven 3.9+, Docker.

```bash
# 1. Start PostgreSQL
docker run -d --name expense-db \
  -e POSTGRES_DB=expensedb \
  -e POSTGRES_USER=expense \
  -e POSTGRES_PASSWORD=localdevpassword123 \
  -p 5432:5432 postgres:16-alpine

# 2. Run the application
export DB_URL=jdbc:postgresql://localhost:5432/expensedb
export DB_USERNAME=expense
export DB_PASSWORD=localdevpassword123
export JWT_SECRET=local-development-only-secret-key-change-me-32

mvn spring-boot:run
```

Open <http://localhost:8080> for the dashboard, or
<http://localhost:8080/swagger-ui.html> for the API console.

### Demo accounts

Seeded automatically on an empty database (disable with `SEED_DEMO_USERS=false`).
Override each password with `SEED_<ROLE>_PASSWORD`.

| Email | Password | Role |
| --- | --- | --- |
| `employee@enterprise.test` | `Employee12345` | Employee |
| `employee2@enterprise.test` | `Employee12345` | Employee |
| `manager@enterprise.test` | `Manager12345` | Manager |
| `finance@enterprise.test` | `Finance12345` | Finance |
| `admin@enterprise.test` | `Admin12345` | Admin |

> These are demonstration credentials for a fresh database. Disable seeding or
> rotate every password before exposing the system to real users.

---

## Testing

```bash
mvn test                              # unit tests
mvn -Dgroups=api test                 # API tests
mvn -Dgroups=contract test            # OpenAPI contract tests
mvn -Dgroups=security test            # security tests
mvn -Pintegration verify              # integration tests (Testcontainers, needs Docker)

BASE_URL=http://localhost:8080 bash scripts/tests/smoke.sh   # smoke tests
BASE_URL=http://localhost:8080 bash scripts/tests/e2e.sh     # end-to-end journey
k6 run tests/performance/load-test.js                        # performance
```

Every stage publishes an HTML and Markdown report under `reports/<stage>/`,
uploaded as a build artifact by CI.

---

## Configuration

All configuration is environment-driven (twelve-factor); nothing secret is committed.

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/expensedb` | JDBC connection string |
| `DB_USERNAME` | `expense` | Database user |
| `DB_PASSWORD` | — | Database password (required in production) |
| `JWT_SECRET` | — | HS256 signing key, **minimum 32 characters** |
| `JWT_EXPIRY_SECONDS` | `3600` | Token lifetime |
| `FINANCE_THRESHOLD` | `500.00` | Amount at which finance approval is required |
| `SEED_DEMO_USERS` | `true` | Seed the demo directory on an empty database |

CI secrets (`DB_PASSWORD`, `JWT_SECRET`) are set on the repository and injected
at deploy time — they never appear in the repository or in logs.

---

## Deployment

Deployment is fully automated through GitHub Actions. See
[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for the full pipeline walkthrough and
[docs/OPERATIONS.md](docs/OPERATIONS.md) for the operator runbook.

| Phase | Tool | What happens |
| --- | --- | --- |
| Quality | Maven | Formatting, static analysis, unit/integration/API/contract/security tests |
| Supply chain | OWASP, Gitleaks, tfsec, Trivy | Dependency, secret, infrastructure and image scanning |
| Package | Docker | Multi-stage build, published to GHCR by commit SHA |
| Provision | Terraform | EC2, security group, Elastic IP, IAM role, key pair |
| Bootstrap | Puppet | Packages, Docker engine, nginx, directories, OS hardening |
| Deploy | Ansible | Renders `.env` + compose + nginx vhost, pulls the image, starts the stack |
| Verify | curl / k6 | Health check, smoke tests, E2E journey, load test |
| Release | GitHub CLI | Version tag and GitHub Release with generated notes |

---

## Security

- **Authentication** — stateless JWT, HS256, signature + issuer + expiry validated on every request.
- **Passwords** — BCrypt, strength 12; hashes never leave the database.
- **Authorization** — role checks at the filter chain and on every controller method, plus ownership and manager-report checks in the service layer.
- **HTTP headers** — HSTS, CSP, `X-Content-Type-Options`, `X-Frame-Options: DENY`, `Referrer-Policy`.
- **Input validation** — Jakarta Bean Validation on every request DTO, with field-level error reporting.
- **SQL injection** — all persistence goes through Spring Data / JPQL with bound parameters; no string-concatenated SQL exists in the codebase.
- **Network** — PostgreSQL is never published to the host or the internet; the app binds loopback only; the security group opens 22/80/443 exclusively.
- **Host** — IMDSv2 required, encrypted EBS root volume, SSH password auth disabled, automatic security updates.
- **Supply chain** — OWASP Dependency-Check, Gitleaks, tfsec and Trivy all gate the pipeline.

Narrow `ssh_ingress_cidr` from `0.0.0.0/0` to your administrative range before
treating a deployment as production.

---

## License

Proprietary — internal enterprise system.
