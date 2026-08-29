#!/usr/bin/env bash
# Installs Puppet (if absent) and applies the masterless bootstrap manifest.
# Idempotent: safe to re-run on every deployment.
set -euo pipefail

MANIFEST_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export DEBIAN_FRONTEND=noninteractive

log() { echo "[puppet-bootstrap] $*"; }

wait_for_apt() {
  # Cloud-init races unattended-upgrades on first boot; wait for the lock.
  for _ in $(seq 1 60); do
    if ! fuser /var/lib/dpkg/lock-frontend >/dev/null 2>&1 \
      && ! fuser /var/lib/apt/lists/lock >/dev/null 2>&1; then
      return 0
    fi
    log "waiting for another apt process to finish"
    sleep 5
  done
  log "apt lock still held after 5 minutes; continuing anyway"
}

install_puppet() {
  if command -v puppet >/dev/null 2>&1; then
    log "puppet already installed: $(puppet --version)"
    return 0
  fi

  log "installing puppet-agent"
  wait_for_apt
  # No cache_valid_time equivalent: always refresh the index on a fresh host.
  apt-get update -y
  apt-get install -y --no-install-recommends puppet
  log "installed puppet $(puppet --version)"
}

apply_manifest() {
  log "applying ${MANIFEST_DIR}/manifests/site.pp"
  # Exit code 2 means "changes applied successfully" — not a failure.
  set +e
  puppet apply \
    --modulepath "${MANIFEST_DIR}/modules" \
    --detailed-exitcodes \
    --verbose \
    "${MANIFEST_DIR}/manifests/site.pp"
  local rc=$?
  set -e

  case "${rc}" in
    0) log "no changes required" ;;
    2) log "changes applied successfully" ;;
    *) log "puppet apply failed with exit code ${rc}"; exit "${rc}" ;;
  esac
}

install_puppet
apply_manifest
log "bootstrap complete"
