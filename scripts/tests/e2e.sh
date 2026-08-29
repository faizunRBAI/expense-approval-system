#!/usr/bin/env bash
# End-to-end test of the full approval journey against the live deployment.
#
#   employee submits -> manager approves -> finance approves -> reimbursed
#
# Requires: BASE_URL
set -euo pipefail

BASE_URL="${BASE_URL:?BASE_URL must be set}"
REPORT_DIR="reports/e2e-tests"
RAW="${REPORT_DIR}/raw.txt"

mkdir -p "${REPORT_DIR}"
: > "${RAW}"

PASSED=0
FAILED=0

record() { echo "$1" | tee -a "${RAW}"; }

check() {
  local name="$1" actual="$2" expected="$3"
  if [ "${actual}" = "${expected}" ]; then
    PASSED=$((PASSED + 1))
    record "PASS | ${name} | ${actual}"
  else
    FAILED=$((FAILED + 1))
    record "FAIL | ${name} | expected=${expected} actual=${actual}"
  fi
}

json_field() {
  printf '%s' "$1" | sed -n "s/.*\"$2\":\"\([^\"]*\)\".*/\1/p"
}

json_number() {
  printf '%s' "$1" | sed -n "s/.*\"$2\":\([0-9][0-9]*\).*/\1/p" | head -n1
}

login() {
  local email="$1" password="$2"
  curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/auth/login" \
    -H 'Content-Type: application/json' \
    -d "{\"email\":\"${email}\",\"password\":\"${password}\"}"
}

record "End-to-end approval journey against ${BASE_URL}"
record "Started $(date -u +%Y-%m-%dT%H:%M:%SZ)"
record "----------------------------------------"

# --- Authenticate all three personas ---------------------------------------
EMPLOYEE_TOKEN="$(json_field "$(login employee@enterprise.test Employee12345)" token)"
MANAGER_TOKEN="$(json_field "$(login manager@enterprise.test Manager12345)" token)"
FINANCE_TOKEN="$(json_field "$(login finance@enterprise.test Finance12345)" token)"

for pair in "employee:${EMPLOYEE_TOKEN}" "manager:${MANAGER_TOKEN}" "finance:${FINANCE_TOKEN}"; do
  role="${pair%%:*}"
  value="${pair#*:}"
  if [ -n "${value}" ]; then
    PASSED=$((PASSED + 1)); record "PASS | ${role} authenticated"
  else
    FAILED=$((FAILED + 1)); record "FAIL | ${role} could not authenticate"
  fi
done

if [ -z "${EMPLOYEE_TOKEN}" ] || [ -z "${MANAGER_TOKEN}" ] || [ -z "${FINANCE_TOKEN}" ]; then
  record "Aborting: authentication failed."
  record "Passed: ${PASSED}  Failed: ${FAILED}"
  exit 1
fi

# --- 1. Employee creates a large claim (needs manager AND finance) ---------
SPENT_ON="$(date -u -d '1 day ago' +%Y-%m-%d 2>/dev/null || date -u -v-1d +%Y-%m-%d)"
CREATE_BODY="$(curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/claims" \
  -H "Authorization: Bearer ${EMPLOYEE_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d "{\"title\":\"E2E conference trip\",\"justification\":\"Automated end-to-end test\",\"currency\":\"USD\",\"items\":[{\"category\":\"TRAVEL\",\"description\":\"Flight\",\"amount\":1200.00,\"spentOn\":\"${SPENT_ON}\",\"receiptReference\":\"E2E-1\"}]}")"

CLAIM_ID="$(json_number "${CREATE_BODY}" id)"
check "claim created in DRAFT" "$(json_field "${CREATE_BODY}" status)" "DRAFT"

if [ -z "${CLAIM_ID}" ]; then
  record "FAIL | could not determine the created claim id"
  record "Passed: ${PASSED}  Failed: $((FAILED + 1))"
  exit 1
fi
record "INFO | claim id = ${CLAIM_ID}, reference = $(json_field "${CREATE_BODY}" reference)"

# --- 2. Employee submits it ------------------------------------------------
SUBMIT_BODY="$(curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/claims/${CLAIM_ID}/submit" \
  -H "Authorization: Bearer ${EMPLOYEE_TOKEN}")"
check "claim submitted" "$(json_field "${SUBMIT_BODY}" status)" "SUBMITTED"

# --- 3. Finance must NOT be able to approve before the manager -------------
EARLY_STATUS="$(curl --silent --output /dev/null --write-out '%{http_code}' --max-time 20 \
  -X POST "${BASE_URL}/api/v1/approvals/${CLAIM_ID}/decision" \
  -H "Authorization: Bearer ${FINANCE_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{"approve":true,"comment":"jumping the queue"}')"
check "finance cannot skip the manager stage" "${EARLY_STATUS}" "403"

# --- 4. Manager approves ---------------------------------------------------
MANAGER_BODY="$(curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/approvals/${CLAIM_ID}/decision" \
  -H "Authorization: Bearer ${MANAGER_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{"approve":true,"comment":"Approved by manager (e2e)"}')"
check "manager approval recorded" "$(json_field "${MANAGER_BODY}" status)" "MANAGER_APPROVED"

# --- 5. Finance approves ---------------------------------------------------
FINANCE_BODY="$(curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/approvals/${CLAIM_ID}/decision" \
  -H "Authorization: Bearer ${FINANCE_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{"approve":true,"comment":"Budget confirmed (e2e)"}')"
check "finance approval recorded" "$(json_field "${FINANCE_BODY}" status)" "FINANCE_APPROVED"

# --- 6. Finance records reimbursement --------------------------------------
REIMBURSE_BODY="$(curl --silent --max-time 20 -X POST "${BASE_URL}/api/v1/approvals/${CLAIM_ID}/reimburse" \
  -H "Authorization: Bearer ${FINANCE_TOKEN}")"
check "claim reimbursed" "$(json_field "${REIMBURSE_BODY}" status)" "REIMBURSED"

# --- 7. A terminal claim cannot be decided again ---------------------------
REPEAT_STATUS="$(curl --silent --output /dev/null --write-out '%{http_code}' --max-time 20 \
  -X POST "${BASE_URL}/api/v1/approvals/${CLAIM_ID}/decision" \
  -H "Authorization: Bearer ${FINANCE_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{"approve":true,"comment":"again"}')"
check "terminal claim rejects further decisions" "${REPEAT_STATUS}" "409"

# --- 8. Employee can track the finished claim ------------------------------
TRACK_BODY="$(curl --silent --max-time 20 "${BASE_URL}/api/v1/claims/${CLAIM_ID}" \
  -H "Authorization: Bearer ${EMPLOYEE_TOKEN}")"
check "employee can track the outcome" "$(json_field "${TRACK_BODY}" status)" "REIMBURSED"

record "----------------------------------------"
record "Passed: ${PASSED}  Failed: ${FAILED}"
record "Finished $(date -u +%Y-%m-%dT%H:%M:%SZ)"

if [ "${FAILED}" -gt 0 ]; then
  echo "E2E tests FAILED (${FAILED} failing checks)" >&2
  exit 1
fi

echo "All ${PASSED} end-to-end checks passed."
