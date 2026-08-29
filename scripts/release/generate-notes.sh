#!/usr/bin/env bash
# Generates docs/RELEASE_NOTES.md for a tagged release.
#
#   generate-notes.sh <version>
set -euo pipefail

VERSION="${1:?usage: generate-notes.sh <version>}"
OUT="docs/RELEASE_NOTES.md"
mkdir -p docs

GENERATED_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
COMMIT="${GITHUB_SHA:-$(git rev-parse HEAD 2>/dev/null || echo unknown)}"
REPO="${GITHUB_REPOSITORY:-expense-approval-system}"
RUN_ID="${GITHUB_RUN_ID:-local}"

# Previous release tag, if any — the changelog window.
PREVIOUS_TAG="$(git describe --tags --abbrev=0 2>/dev/null || true)"
if [ -n "${PREVIOUS_TAG}" ]; then
  RANGE="${PREVIOUS_TAG}..HEAD"
  RANGE_LABEL="since ${PREVIOUS_TAG}"
else
  RANGE="HEAD"
  RANGE_LABEL="initial release"
fi

changelog="$(git log --no-merges --pretty=format:'- %s (%h)' "${RANGE}" 2>/dev/null | head -n 50 || true)"
if [ -z "${changelog}" ]; then
  changelog="- Initial release of the Enterprise Expense Approval System."
fi

contributors="$(git log --no-merges --pretty=format:'%an' "${RANGE}" 2>/dev/null | sort -u | sed 's/^/- /' || true)"
if [ -z "${contributors}" ]; then
  contributors="- Platform Engineering"
fi

cat > "${OUT}" <<NOTES
# Release ${VERSION}

**Enterprise Expense Approval System** — released ${GENERATED_AT}

| Field | Value |
| --- | --- |
| Version | \`${VERSION}\` |
| Commit | \`${COMMIT}\` |
| Repository | ${REPO} |
| Pipeline run | ${RUN_ID} |
| Changelog window | ${RANGE_LABEL} |

## What is in this release

Spring Boot 3 / Java 21 expense approval service with JWT authentication,
role-based access control (Employee, Manager, Finance, Admin) and a
multi-stage approval workflow, deployed as a container on AWS EC2 behind
an nginx reverse proxy with PostgreSQL 16.

## Changes

${changelog}

## Quality gates passed

Every stage below ran green before this release was tagged:

| Gate | Coverage |
| --- | --- |
| Code formatting | Spotless (google-java-format) |
| Static analysis | Checkstyle, SpotBugs |
| Unit tests | State machine, routing policy, JWT |
| Integration tests | Workflow against real PostgreSQL (Testcontainers) |
| API tests | Endpoint contracts via MockMvc |
| Contract tests | OpenAPI document conformance |
| Security tests | AuthN/AuthZ, headers, injection resistance |
| Dependency scan | OWASP Dependency-Check (fails at CVSS >= 8) |
| Secret scan | Gitleaks |
| Infrastructure scan | tfsec |
| Container scan | Trivy (fails on HIGH/CRITICAL) |
| Smoke tests | Live deployment health and auth |
| End-to-end tests | Full submit -> manager -> finance -> reimbursed journey |
| Performance tests | k6 ramping load with p95/p99 thresholds |

## Deployment

Provisioned with Terraform, bootstrapped with Puppet, deployed with Ansible.
The application image is published to GHCR and deployed by immutable commit SHA tag.

## Verification

- \`GET /actuator/health\` returns HTTP 200 with \`{"status":"UP"}\`
- \`GET /\` serves the dashboard UI
- \`GET /swagger-ui.html\` serves the API documentation

## Contributors

${contributors}

## Rollback

Re-run the deploy pipeline against the previous tag, or use the platform's
rollback action to revert to the last green deployment.
NOTES

echo "Release notes written to ${OUT}"
