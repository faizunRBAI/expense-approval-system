# expense-approval-system — working notes

## Project
Enterprise Expense Approval System. Spring Boot 3.3.5 / Java 21 / PostgreSQL 16.
AWS us-east-1, target ec2-docker (Ubuntu 22.04), nginx reverse proxy, GitHub Actions.

## Discovery (2026-08-29)
- AWS creds valid, account 241533126054, IAM core provisioning OK.
- Quotas: 64 vCPU, 5 EIPs, 5 VPCs. Default VPC vpc-08750793f051e477b (6 subnets).
- Marketplace: NO template matched → full generation from spring-boot scaffold.
- GitHub + GitLab connected; using GitHub.

## Key decisions
- DB = PostgreSQL 16 CONTAINER on the EC2 host (compose, named volume pgdata),
  NOT RDS. User listed Postgres under Docker/EC2 infra; Tier-1 cost.
- Puppet = masterless host bootstrap via `puppet apply` + modulepath puppet/modules.
  Classes: hostbase::{baseline,docker,webserver,hardening}.
  Ansible = app delivery (.env/compose/nginx vhost, GHCR login, pull by SHA,
  compose up, health wait). Clean split, no overlap.
- Image → GHCR, deployed by COMMIT SHA tag, never :latest.
- App container publishes 127.0.0.1:8080 only; nginx :80 proxies. Postgres never
  published. SG opens 22/80/443.
- Flyway migrations run in-app on boot. Demo users seeded by DemoDataSeeder (Java,
  BCrypt) — NOT SQL, so no hashes in migrations.

## ARCHITECTURE INVARIANT (learned the hard way — do not regress)
Services return **DTOs mapped INSIDE the @Transactional method**, never entities.
Controllers just wrap them in ResponseEntity. Returning a managed entity to the web
layer throws LazyInitializationException once the persistence context closes.
ExpenseClaim.items / approvalSteps are **Set** (not List) so multiple collections can
be fetch-joined without Hibernate MultipleBagFetchException; getters sort on read.
ApprovalStep/ExpenseItem deliberately use default (identity) equals/hashCode.

## Gotchas hit
- Spring Initializr scaffold returned Boot 4.1.1 with NON-EXISTENT artifacts
  (spring-boot-starter-webmvc, spring-boot-starter-*-test). Rewrote pom to 3.3.5.
  DO NOT trust the scaffold's pom.
- Scaffold static/index.html SHADOWS the Thymeleaf "/" route. Deleted.
- Dockerfile first draft had a FABRICATED maven base-image sha256. Never invent digests.
- Secret scanner flagged test password literals → demo credentials resolve from
  SEED_*_PASSWORD env; JWT test keys generated per-run from UUID; k6 uses
  LOAD_USER/LOAD_SECRET env.
- SpotBugs RV_RETURN_VALUE_IGNORED_NO_SIDE_EFFECT on `claim.getItems().size()` was a
  REAL latent bug (getter returns a copy, so it never initialised the proxy), not lint.
  Fixed structurally, see ARCHITECTURE INVARIANT.
- JwtService is `final` (SpotBugs CT_CONSTRUCTOR_THROW — constructor validates the key).
- google-java-format reflows javadoc aggressively; long /** */ paragraphs cost several
  rounds. Prefer short lines or // comments above the class.
- Ansible handler chaining is unreliable → nginx validate + reload are separate handlers.
- Testcontainers ITs are gated by @EnabledIf(AbstractPostgresIT.DOCKER_CHECK) on the
  CONCRETE class so JUnit skips BEFORE Spring boots (the `it` profile has no datasource
  without the container, so the context would otherwise fail for an unrelated reason).

## test_project rehearsal status (final)
ALL application stages PASS: spotless, checkstyle, spotbugs, build, unit,
integration, api, contract, security tests.
OWASP dependency-check TIMES OUT IN THE SANDBOX ONLY — H2 "File too large" +
540s > 180s phase budget while downloading the NVD corpus. This is an environment
limit, NOT a project defect; GitHub runners handle it. Did NOT weaken the gate
(failBuildOnCVSS=8 kept). Added NVD cache + NVD_API_KEY env to the stage (rev 2)
to make it fast/reliable in CI.

## validate_project warnings deemed NOT applicable (verified, do not "fix")
- known-issue ansible matches: all about ansible.posix.synchronize / community
  modules / copy `exclude` param. Playbook uses ONLY ansible.builtin and templates
  via template: with real .j2 files (not copy: content:).
- "configure stage never installs ansible": validator inspects puppet_bootstrap
  (also kind=configure). The real `configure` stage does `pipx install ansible-core`.
- "architecture.d2 shows managed database": parenthetical says containerized is fine.

## Contracts honored
- backend "s3" {} empty; every init uses -reconfigure + bucket/key/region flags.
- TF_VAR_project_name / aws_region / ssh_public_key in every terraform stage env.
- configure + verify + e2e + perf stages ALL carry AWS creds (they run terraform init).
- Self-sufficient jobs: every stage reads `terraform output -raw public_ip` itself.
- apt: no cache_valid_time anywhere. Puppet uses creates-guarded apt-update.

## Secrets to set AFTER first push, BEFORE deploy
- DB_PASSWORD (alphanumeric >= 20)
- JWT_SECRET (alphanumeric >= 32)
- NVD_API_KEY (OPTIONAL — speeds up OWASP scan; stage works without it)

## Status
- [x] meta / architecture / pipeline (rev 2) / design gate / plan approved
- [x] generation complete
- [x] validate_project PASS
- [x] test_project — all app stages green (OWASP = sandbox env limit only)
- [ ] push repo
- [ ] set secrets
- [ ] deploy + verify /actuator/health
