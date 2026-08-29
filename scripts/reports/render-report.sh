#!/usr/bin/env bash
# Renders an HTML + Markdown report for one pipeline stage.
#
#   render-report.sh <slug> <title> [source-path]
#
# The source path may be a directory of surefire/failsafe XML, a single file,
# or absent. The report always renders — a missing source becomes a documented
# "no artifacts produced" note rather than a failed step.
set -euo pipefail

SLUG="${1:?usage: render-report.sh <slug> <title> [source]}"
TITLE="${2:?usage: render-report.sh <slug> <title> [source]}"
SOURCE="${3:-}"

REPORT_DIR="reports/${SLUG}"
mkdir -p "${REPORT_DIR}"

MD="${REPORT_DIR}/report.md"
HTML="${REPORT_DIR}/report.html"

GENERATED_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
COMMIT="${GITHUB_SHA:-local}"
RUN_ID="${GITHUB_RUN_ID:-local}"

total=0
failures=0
errors=0
skipped=0
detail_rows=""

collect_surefire() {
  local dir="$1"
  local xml
  while IFS= read -r xml; do
    [ -f "${xml}" ] || continue
    local t f e s name
    t="$(sed -n 's/.*<testsuite[^>]*tests="\([0-9]*\)".*/\1/p' "${xml}" | head -n1)"
    f="$(sed -n 's/.*<testsuite[^>]*failures="\([0-9]*\)".*/\1/p' "${xml}" | head -n1)"
    e="$(sed -n 's/.*<testsuite[^>]*errors="\([0-9]*\)".*/\1/p' "${xml}" | head -n1)"
    s="$(sed -n 's/.*<testsuite[^>]*skipped="\([0-9]*\)".*/\1/p' "${xml}" | head -n1)"
    name="$(sed -n 's/.*<testsuite[^>]*name="\([^"]*\)".*/\1/p' "${xml}" | head -n1)"

    t="${t:-0}"; f="${f:-0}"; e="${e:-0}"; s="${s:-0}"; name="${name:-$(basename "${xml}")}"

    total=$((total + t))
    failures=$((failures + f))
    errors=$((errors + e))
    skipped=$((skipped + s))

    local verdict="PASSED"
    if [ "$((f + e))" -gt 0 ]; then verdict="FAILED"; fi

    detail_rows="${detail_rows}| ${name} | ${t} | $((f + e)) | ${s} | ${verdict} |"$'\n'
  done < <(find "${dir}" -name 'TEST-*.xml' -type f 2>/dev/null || true)
}

summary_note="No machine-readable artifacts were produced by this stage."

if [ -n "${SOURCE}" ] && [ -d "${SOURCE}" ]; then
  collect_surefire "${SOURCE}"
  if [ "${total}" -gt 0 ]; then
    summary_note="Parsed $(find "${SOURCE}" -name 'TEST-*.xml' -type f | wc -l | tr -d ' ') test suite report(s)."
  fi
elif [ -n "${SOURCE}" ] && [ -f "${SOURCE}" ]; then
  summary_note="Source artifact: \`${SOURCE}\` ($(wc -c < "${SOURCE}" | tr -d ' ') bytes)."
  cp "${SOURCE}" "${REPORT_DIR}/$(basename "${SOURCE}")" 2>/dev/null || true
fi

# Shell-based stages write a raw.txt of PASS/FAIL lines.
if [ -f "${REPORT_DIR}/raw.txt" ]; then
  raw_pass="$(grep -c '^PASS' "${REPORT_DIR}/raw.txt" || true)"
  raw_fail="$(grep -c '^FAIL' "${REPORT_DIR}/raw.txt" || true)"
  total=$((total + raw_pass + raw_fail))
  failures=$((failures + raw_fail))
  summary_note="Parsed ${raw_pass} passing and ${raw_fail} failing checks from raw output."
  while IFS= read -r line; do
    case "${line}" in
      PASS*) detail_rows="${detail_rows}| ${line#PASS | } | 1 | 0 | 0 | PASSED |"$'\n' ;;
      FAIL*) detail_rows="${detail_rows}| ${line#FAIL | } | 1 | 1 | 0 | FAILED |"$'\n' ;;
      *) : ;;
    esac
  done < "${REPORT_DIR}/raw.txt"
fi

passed=$((total - failures - errors - skipped))
[ "${passed}" -lt 0 ] && passed=0

VERDICT="PASSED"
BADGE_COLOR="#15803d"
if [ "$((failures + errors))" -gt 0 ]; then
  VERDICT="FAILED"
  BADGE_COLOR="#b91c1c"
elif [ "${total}" -eq 0 ]; then
  VERDICT="NO DATA"
  BADGE_COLOR="#b45309"
fi

# ---------------------------- Markdown -------------------------------------
{
  echo "# ${TITLE}"
  echo
  echo "**Result:** ${VERDICT}"
  echo
  echo "| Field | Value |"
  echo "| --- | --- |"
  echo "| Stage | ${SLUG} |"
  echo "| Generated | ${GENERATED_AT} |"
  echo "| Commit | \`${COMMIT}\` |"
  echo "| Run | ${RUN_ID} |"
  echo
  echo "## Summary"
  echo
  echo "| Total | Passed | Failed | Skipped |"
  echo "| ---: | ---: | ---: | ---: |"
  echo "| ${total} | ${passed} | $((failures + errors)) | ${skipped} |"
  echo
  echo "${summary_note}"
  if [ -n "${detail_rows}" ]; then
    echo
    echo "## Detail"
    echo
    echo "| Item | Tests | Failed | Skipped | Result |"
    echo "| --- | ---: | ---: | ---: | --- |"
    printf '%s' "${detail_rows}"
  fi
} > "${MD}"

# ------------------------------ HTML ---------------------------------------
{
  cat <<HTML_HEAD
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<title>${TITLE} — Expense Approval System</title>
<style>
 body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
        margin: 2rem auto; max-width: 960px; color: #0f172a; line-height: 1.5; padding: 0 1rem; }
 h1 { margin-bottom: 0.25rem; }
 .badge { display: inline-block; padding: 0.2rem 0.75rem; border-radius: 999px; color: #fff;
          font-weight: 700; font-size: 0.85rem; background: ${BADGE_COLOR}; }
 .meta { color: #64748b; font-size: 0.9rem; margin-bottom: 1.5rem; }
 table { border-collapse: collapse; width: 100%; margin: 1rem 0 2rem; font-size: 0.92rem; }
 th, td { border-bottom: 1px solid #e2e8f0; padding: 0.5rem 0.6rem; text-align: left; }
 th { background: #f8fafc; font-size: 0.78rem; text-transform: uppercase; letter-spacing: 0.04em; color: #475569; }
 td.num, th.num { text-align: right; }
 .PASSED { color: #15803d; font-weight: 600; }
 .FAILED { color: #b91c1c; font-weight: 600; }
 .cards { display: flex; gap: 1rem; flex-wrap: wrap; }
 .card { border: 1px solid #e2e8f0; border-radius: 10px; padding: 0.8rem 1.2rem; min-width: 120px; }
 .card .k { font-size: 0.75rem; text-transform: uppercase; color: #64748b; letter-spacing: 0.04em; }
 .card .v { font-size: 1.6rem; font-weight: 650; }
</style>
</head>
<body>
<h1>${TITLE}</h1>
<p><span class="badge">${VERDICT}</span></p>
<p class="meta">Stage <code>${SLUG}</code> &middot; generated ${GENERATED_AT} &middot;
   commit <code>${COMMIT}</code> &middot; run ${RUN_ID}</p>

<div class="cards">
  <div class="card"><div class="k">Total</div><div class="v">${total}</div></div>
  <div class="card"><div class="k">Passed</div><div class="v">${passed}</div></div>
  <div class="card"><div class="k">Failed</div><div class="v">$((failures + errors))</div></div>
  <div class="card"><div class="k">Skipped</div><div class="v">${skipped}</div></div>
</div>

<p>${summary_note}</p>
HTML_HEAD

  if [ -n "${detail_rows}" ]; then
    echo '<h2>Detail</h2>'
    echo '<table><thead><tr><th>Item</th><th class="num">Tests</th><th class="num">Failed</th><th class="num">Skipped</th><th>Result</th></tr></thead><tbody>'
    printf '%s' "${detail_rows}" | while IFS='|' read -r _ name t f s verdict _rest; do
      [ -z "${name// /}" ] && continue
      v="$(echo "${verdict}" | tr -d ' ')"
      echo "<tr><td>$(echo "${name}" | sed 's/^ *//; s/ *$//')</td><td class=\"num\">$(echo "${t}" | tr -d ' ')</td><td class=\"num\">$(echo "${f}" | tr -d ' ')</td><td class=\"num\">$(echo "${s}" | tr -d ' ')</td><td class=\"${v}\">${v}</td></tr>"
    done
    echo '</tbody></table>'
  fi

  echo '</body></html>'
} > "${HTML}"

echo "Report written: ${MD} and ${HTML} (verdict: ${VERDICT})"
