# Masterless Puppet bootstrap for the Expense Approval System host.
#
# Responsibility split:
#   Puppet  — host baseline: packages, Docker engine, nginx, users, directories, hardening.
#   Ansible — application delivery: image pull, .env rendering, compose up, health checks.
#
# Classes live under puppet/modules/hostbase/manifests and are resolved via --modulepath.

node default {
  include hostbase::baseline
  include hostbase::docker
  include hostbase::webserver
  include hostbase::hardening
}
