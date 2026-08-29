# Architecture

The authoritative source is [`.udap/architecture.d2`](../.udap/architecture.d2).
This document explains the reasoning behind it.

## Context

A single-region, single-node deployment sized for an internal enterprise tool:
tens to low hundreds of employees, dozens of claims per day, no hard uptime SLA.
The design deliberately stops at that scale — see *Deliberate omissions* below.

## Component view

```
                    ┌─────────────────────────────────────────────┐
   Employees        │  AWS us-east-1 · default VPC                │
   Managers  ──────>│                                             │
   Finance          │   Elastic IP ──> Security Group 22/80/443   │
   Admins           │        │                                    │
                    │        v                                    │
                    │   EC2 t3.small · Ubuntu 22.04               │
                    │   ┌───────────────────────────────────────┐ │
                    │   │ nginx :80  (reverse proxy, host)      │ │
                    │   │    │ proxy_pass                       │ │
                    │   │    v                                  │ │
                    │   │ app  127.0.0.1:8080 (container)       │ │
                    │   │    │ JDBC over the internal network   │ │
                    │   │    v                                  │ │
                    │   │ postgres:16 (container, not published)│ │
                    │   │    └── pgdata volume                  │ │
                    │   └───────────────────────────────────────┘ │
                    │   IAM role: SSM + CloudWatch                │
                    └─────────────────────────────────────────────┘
                                     ^
                       GitHub Actions │ Puppet bootstrap, Ansible deploy
                       GHCR ──────────┘ docker pull by commit SHA
```

## Components and responsibilities

| Component | Responsibility | Why this choice |
| --- | --- | --- |
| **Elastic IP** | Stable public address | The instance's ephemeral IP changes on stop/start, which would break DNS and the verify stage's cached address |
| **Security group** | Network boundary | Only 80/443 (public) and 22 (administrative) are open; everything else is denied by default |
| **EC2 t3.small** | Compute | 2 GiB RAM comfortably runs a JVM plus PostgreSQL for this workload; burstable credits suit spiky internal traffic |
| **IAM role** | Instance identity | SSM for keyless console access, CloudWatch for log publication — no static credentials on the host |
| **nginx** | Reverse proxy | Terminates public traffic on 80, adds forwarded headers, keeps the app off a public high port, and is the TLS termination point when a domain is added |
| **App container** | Business logic | Immutable artifact built once in CI and deployed by commit SHA — the image that passed the tests is the image that runs |
| **PostgreSQL container** | Persistence | ACID guarantees for approval state; a named volume survives container replacement |

## Key decisions

### PostgreSQL on the host, not RDS

The requirement listed PostgreSQL alongside Docker and EC2 rather than as a
managed service. A container on the same host keeps the deployment to one
billable instance and one network hop. The trade-off is explicit: **no automated
backups, no Multi-AZ failover, no point-in-time recovery.** Moving to RDS is a
contained change — swap the container for an `aws_db_instance`, allow the app
security group on 5432, and point `DB_URL` at the terraform output. The
application needs no code change.

### Puppet bootstraps, Ansible deploys

Two configuration-management tools with one boundary between them:

- **Puppet** owns the *host baseline* — a masterless `puppet apply` installs
  packages, the Docker engine, nginx, deployment directories, SSH hardening and
  unattended upgrades. This is state that changes rarely and is identical for
  every deployment of this system.
- **Ansible** owns the *application release* — renders `.env`, `compose.yaml`
  and the nginx vhost, authenticates to GHCR, pulls the tagged image, starts the
  stack and waits for health. This changes on every deploy.

Neither tool manages the other's resources, so a redeploy never fights the
bootstrap and a re-bootstrap never disturbs a running release.

### Immutable image tags

The pipeline builds one image and tags it with the commit SHA. Ansible deploys
that exact tag. `latest` is never deployed, so the artifact that passed every
quality gate is provably the artifact running in production, and a rollback is
simply redeploying an earlier SHA.

### Loopback binding

The app container publishes to `127.0.0.1:8080`, not `0.0.0.0:8080`. Even if the
security group were misconfigured, the application is unreachable except through
nginx. PostgreSQL is not published at all — it is reachable only on the compose
network.

### Self-sufficient pipeline stages

Every stage that needs an infrastructure value re-runs `terraform init` with the
same backend flags and reads `terraform output -raw` itself, rather than
threading values through job outputs. Values derived from the project name are
masked by GitHub's secret redaction and are silently dropped from job outputs —
reading from state avoids that failure class entirely.

## Data model

```
users ──< expense_claims ──< expense_items
  │             │
  │             └──< approval_steps >── users (decided_by)
  │
  └── manager_id ──> users   (self-referencing reporting line)

audit_events (claim_id, actor_email, action, detail, occurred_at)
```

- `expense_claims.version` provides optimistic locking, so two approvers acting
  on the same claim concurrently cannot both win.
- `approval_steps` has a unique constraint on `(claim_id, stage_order)` — the
  workflow cannot grow duplicate stages.
- Check constraints mirror the Java enums at the database level, so invalid
  states cannot be written even by a direct SQL client.
- `audit_events` is append-only; nothing in the application updates or deletes it.

## Well-Architected assessment

| Pillar | Position |
| --- | --- |
| **Operational excellence** | Everything is code: Terraform, Puppet, Ansible, pipeline spec. Health, metrics and Prometheus endpoints are exposed. Reports are published per stage. |
| **Security** | JWT + BCrypt + RBAC, hardened headers, validated input, parameterised queries, IMDSv2, encrypted volume, no published database port, four scanners gating the pipeline. |
| **Reliability** | `restart: unless-stopped` on both containers, health-gated startup ordering, Elastic IP for a stable address, optimistic locking against concurrent approvals. **Single node — an instance failure is an outage.** |
| **Performance efficiency** | Connection pool bounded at 10, JVM heap capped at 75% of container memory, gzip and keepalive at the proxy, k6 thresholds enforced in CI. |
| **Cost optimization** | One t3.small, one EBS volume, no load balancer, no NAT gateway, GHCR free tier. ~$17–20/month. |
| **Sustainability** | Right-sized single instance; no idle standby capacity. |

## Deliberate omissions

Not built, because nothing in the requirements demanded them. Each is a
contained addition:

- **Managed database (RDS)** — automated backups, Multi-AZ, PITR.
- **Load balancer + ACM** — real HTTPS on a custom domain; nginx is already configured for it.
- **Autoscaling** — horizontal scale needs an ALB and externalised sessions (the app is already stateless).
- **Centralised monitoring** — Prometheus metrics are exposed but nothing scrapes them yet.
- **Automated backups** — `pg_dump` to S3 on a schedule with lifecycle retention.
- **Multi-region / DR** — single region, no replication.
