# Deployment Guide

How this system reaches AWS, what each pipeline stage does, and how to verify
the result. Written for someone who did not build it.

## Prerequisites

| Requirement | Detail |
| --- | --- |
| AWS account | Permissions for EC2, VPC, IAM role creation, Elastic IP |
| GitHub repository | With Actions enabled and GHCR package write permission |
| Terraform state bucket | Provided by the platform as the `TF_STATE_BUCKET` secret |
| SSH keypair | Generated and stored by the platform; delivered as `SSH_PRIVATE_KEY` / `SSH_PUBLIC_KEY` |

### Repository secrets

Set automatically by the platform at deploy time:

| Secret | Purpose |
| --- | --- |
| `PROJECT_NAME` | Resource name prefix and terraform state key |
| `TF_STATE_BUCKET` | Terraform remote state bucket |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | Cloud credentials |
| `SSH_USER`, `SSH_PRIVATE_KEY`, `SSH_PUBLIC_KEY` | Host access (user derives from the OS — `ubuntu` here) |

Set explicitly for this application:

| Secret | Requirement |
| --- | --- |
| `DB_PASSWORD` | Alphanumeric, ≥ 20 characters |
| `JWT_SECRET` | Alphanumeric, ≥ 32 characters (HS256 minimum key length) |

Both are generated as strictly alphanumeric strings: `%` breaks properties
interpolation, `$` breaks shell and YAML, and `:@/?#` break connection URLs.

## Pipeline stages

The workflow is rendered from [`.udap/pipeline.yaml`](../.udap/pipeline.yaml).
**Never edit `.github/workflows/deploy.yml` directly** — it is regenerated from
the spec and your changes will be overwritten.

```
format
  ├─> static_analysis ─────────────┐
  └─> build ──> unit_tests ────────┤
                integration_tests ─┤
                api_contract_tests ┤
                security_tests ────┘
                        │
                        v
                 docker_publish        (GHCR, Trivy scan)
                        │
                        v
                 terraform_plan
                        │
                        v
                 provision             (terraform apply)
                        │
                        v
                 puppet_bootstrap      (host baseline)
                        │
                        v
                 configure             (ansible deploy)
                        │
                        v
                 verify                (health + smoke)
                     │        │
                     v        v
              e2e_tests    performance_tests
                     └────┬───┘
                          v
                       release         (tag + GitHub Release)
```

| Stage | What it proves |
| --- | --- |
| `format` | Source matches google-java-format (Spotless) |
| `static_analysis` | No Checkstyle violations, no SpotBugs findings |
| `build` | The project compiles and packages |
| `unit_tests` | State machine, routing policy and JWT logic are correct |
| `integration_tests` | The workflow behaves correctly against real PostgreSQL |
| `api_contract_tests` | Endpoints behave as specified and match the OpenAPI document |
| `security_tests` | AuthN/AuthZ hold, headers are set, injection is neutralised, dependencies are clean, no secrets committed, IaC passes tfsec |
| `docker_publish` | The image builds, passes Trivy (HIGH/CRITICAL block) and is pushed to GHCR by commit SHA |
| `terraform_plan` | The IaC is formatted, valid, and its plan is reviewable |
| `provision` | Infrastructure exists and matches the configuration |
| `puppet_bootstrap` | The host has Docker, nginx, directories and hardening |
| `configure` | The tagged image is running behind nginx with a healthy database |
| `verify` | `/actuator/health` is 200/UP and the smoke suite passes |
| `e2e_tests` | The full approval journey works against the live system |
| `performance_tests` | Latency and error-rate thresholds hold under ramping load |
| `release` | A version tag and GitHub Release exist with generated notes |

## Terraform state contract

Every `terraform init` in every stage uses exactly these flags:

```bash
terraform init -input=false -reconfigure \
  -backend-config="bucket=${TF_STATE_BUCKET}" \
  -backend-config="key=${PROJECT_NAME}/terraform.tfstate" \
  -backend-config="region=us-east-1"
```

The key is deterministic, so a retry always finds the previous attempt's state
and Terraform reconciles partial infrastructure itself.

> If Terraform reports resources that "already exist", the init flags drifted.
> **Fix the init flags — never write import scripts around lost state.**

The backend block in `infra/versions.tf` is intentionally empty: backend blocks
cannot use variables, and a hardcoded key would share state across branches.

## What gets provisioned

| Resource | Configuration |
| --- | --- |
| `aws_instance.app` | t3.small, Ubuntu 22.04 (Canonical AMI lookup), 30 GiB encrypted gp3, IMDSv2 required, detailed monitoring |
| `aws_eip.app` | Elastic IP associated with the instance |
| `aws_security_group.app` | Ingress 80, 443 (world), 22 (`ssh_ingress_cidr`); egress all |
| `aws_iam_role.app` | Assumed by EC2; `AmazonSSMManagedInstanceCore` + `CloudWatchAgentServerPolicy` |
| `aws_key_pair.app` | Registered from the `SSH_PUBLIC_KEY` secret |

Networking reuses the account's default VPC — the pre-flight probe confirmed it
exists with six subnets. No VPC, NAT gateway or load balancer is created.

## First deployment

1. Push the repository (the platform's create-and-push action).
2. Set `DB_PASSWORD` and `JWT_SECRET` as repository secrets.
3. Trigger the deploy. Provisioning takes roughly 3–5 minutes; Puppet bootstrap
   another 3–4 (Docker engine install dominates); Ansible deploy 2–3.
4. The verify stage prints the application URL and asserts health.

## Verifying a deployment

```bash
BASE_URL="http://<elastic-ip>"

curl -fsS "${BASE_URL}/actuator/health"        # {"status":"UP", ...}
curl -fsS -o /dev/null -w '%{http_code}\n' "${BASE_URL}/"   # 200
curl -fsS "${BASE_URL}/v3/api-docs" | head -c 200           # OpenAPI document

BASE_URL="${BASE_URL}" bash scripts/tests/smoke.sh
BASE_URL="${BASE_URL}" bash scripts/tests/e2e.sh
```

Or read it from state:

```bash
cd infra && terraform output -raw app_url
```

## Rollback

Each image is tagged with its commit SHA, so rolling back is redeploying an
earlier commit:

1. Use the platform's rollback action — it reverts to the last green deploy's
   commit and redeploys in one approval. Re-applying the previous Terraform
   configuration *is* the infrastructure rollback.
2. Or manually: `docker compose` on the host still holds the previous image;
   change `APP_IMAGE_TAG` in `/opt/expense-app/.env` and re-run
   `docker compose up -d`. Treat this as an emergency measure only — the next
   pipeline run will overwrite it.

Database migrations are forward-only (Flyway). A rollback that must also undo a
schema change requires a new compensating migration; never edit an applied one.

## Teardown

Use the platform's destroy action, which dispatches the rendered
`destroy.yml` workflow (`terraform destroy` against the same backend).

**The `pgdata` volume is destroyed with the instance.** Take a dump first if the
data matters:

```bash
ssh ubuntu@<elastic-ip> \
  'sudo docker exec expense-app-postgres-1 pg_dump -U expense expensedb' > backup.sql
```
