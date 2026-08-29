#!/usr/bin/env bash
# Post-deployment smoke tests against the live application.
# Requires: BASE_URL (e.g. http://203.0.113.10)
set -euo pipefail

BASE_URL="${BASE_URL:?BASE_URL must be set}"
REPORT_DIR="reports/smoke-tests"
RAW="${REPORT_DIR}/raw.txt"

mkdir -p "${REPORT_DIR}"
: > "${RAW}"

PASSED=0
FAILED=0

record() {
  echo "$1" | tee -a "${RAW}"
}

check() {
  local name="$1"
  local actual="$2"
  local expected="$3"

  if [ "${actual}" = "${expected}" ]; then
    PASSED=$((PASSED + 1))
    record "PASS | ${name} | expected=${expected} actual=${actual}"
  else
    FAILED=$((FAILED + 1))
    record "FAIL | ${name} | expected=${expected} actual=${actual}"
  fi
}

contains() {
  local name="$1"
  local haystack="$2"
  local needle="$3"

  if printf '%s' "${haystack}" | grep -q "${needle}"; then
    PASSED=$((PASSED + 1))
    record "PASS | ${name} | found '${needle}'"
  else
    FAILED=$((FAILED + 1))
    record "FAIL | ${name} | missing '${needle}'"
  fi
}

status_of() {
  curl --silent --output /dev/null --write-out '%{http_code}' --max-time 20 "$1"
}

record "Smoke tests against ${BASE_URL}"
record "Started $(date -u +%Y-%m-%dT%H:%M:%SZ)"
record "----------------------------------------"

# 1. Health endpoint
HEALTH_BODY="$(curl --silent --fail --max-time 20 "${BASE_URL}/actuator/health")"
check "health endpoint returns 200" "$(status_of "${BASE_URL}/actuator/health")" "200"
contains "health reports UP" "${HEALTH_BODY}" '"status":"UP"'

# 2. Home page serves the dashboard UI
HOME_BODY="$(curl --silent --fail --max-time 20 "${BASE_URL}/")"
check "home page returns 200" "$(status_of "${BASE_URL}/")" "200"
contains "home page renders the dashboard" "${HOME_BODY}" "Expense Approval System"

# 3. OpenAPI document is published
check "openapi document is served" "$(status_of "${BASE_URL}/v3/api-docs")" "200"
check "swagger ui is served" "$(status_of "${BASE_URL}/swagger-ui/index.html")" "200"

# 4. Protected endpoints reject anonymous callers
check "claims API rejects anonymous access" "$(status_of "${BASE_URL}/api/v1/claims")" "401"
check "admin API rejects anonymous access" "$(status_of "${BASE_URL}/api/v1/admin/users")" "401"

# 5. Authentication works end to end
LOGIN_BODY="$(curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"email":"employee@enterprise.test","password":"Employee12345"}')"
contains "login issues a JWT" "${LOGIN_BODY}" '"token"'

TOKEN="$(printf '%s' "${LOGIN_BODY}" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')"
if [ -z "${TOKEN}" ]; then
  record "FAIL | could not extract a token; aborting authenticated checks"
  FAILED=$((FAILED + 1))
else
  AUTH_STATUS="$(curl --silent --output /dev/null --write-out '%{http_code}' --max-time 20 \
    -H "Authorization: Bearer ${TOKEN}" "${BASE_URL}/api/v1/claims")"
  check "authenticated claims listing returns 200" "${AUTH_STATUS}" "200"

  DASH_STATUS="$(curl --silent --output /dev/null --write-out '%{http_code}' --max-time 20 \
    -H "Authorization: Bearer ${TOKEN}" "${BASE_URL}/api/v1/dashboard/summary")"
  check "dashboard summary returns 200" "${DASH_STATUS}" "200"
fi

# 6. Security headers are present at the edge
HEADERS="$(curl --silent --head --max-time 20 "${BASE_URL}/")"
contains "X-Content-Type-Options header" "${HEADERS}" "X-Content-Type-Options"
contains "X-Frame-Options header" "${HEADERS}" "X-Frame-Options"
contains "Content-Security-Policy header" "${HEADERS}" "Content-Security-Policy"

record "----------------------------------------"
record "Passed: ${PASSED}  Failed: ${FAILED}"
record "Finished $(date -u +%Y-%m-%dT%H:%M:%SZ)"

if [ "${FAILED}" -gt 0 ]; then
  echo "Smoke tests FAILED (${FAILED} failing checks)" >&2
  exit 1
fi

echo "All ${PASSED} smoke checks passed."
