# Operations Runbook

Procedures for running this system. Written to be executable at 03:00 by someone
who did not build it.

## System summary

| Fact | Value |
| --- | --- |
| Application | Spring Boot 3 (Java 21) in a container, published on `127.0.0.1:8080` |
| Database | PostgreSQL 16 container, internal network only, `pgdata` named volume |
| Proxy | nginx on port 80, vhost `/etc/nginx/sites-enabled/expense-app.conf` |
| Host | EC2 Ubuntu 22.04, SSH user `ubuntu` |
| Compose project | `expense-app`, files under `/opt/expense-app` |
| Health | `GET /actuator/health` |
| Metrics | `GET /actuator/prometheus` (localhost only, via nginx allow-list) |
| Logs | `docker compose logs`, nginx logs in `/var/log/nginx/expense-app.*.log` |

## Access

```bash
ssh ubuntu@<elastic-ip>          # SSH with the deploy key
aws ssm start-session --target <instance-id>   # keyless, via the IAM role
```

## Health checks

```bash
# From anywhere
curl -fsS http://<elastic-ip>/actuator/health

# On the host
curl -fsS http://127.0.0.1:8080/actuator/health
sudo docker compose -f /opt/expense-app/compose.yaml ps
```

Healthy output shows both containers `Up` and the app `(healthy)`.

---

## Incident: the site returns 502 Bad Gateway

nginx is up but cannot reach the application.

```bash
# 1. Is the app container running?
sudo docker compose -f /opt/expense-app/compose.yaml ps

# 2. What did it say before it stopped?
sudo docker compose -f /opt/expense-app/compose.yaml logs --tail 100 app

# 3. Is it listening on loopback?
sudo ss -tlnp | grep 8080
```

| Finding | Cause | Action |
| --- | --- | --- |
| Container is restarting | App crashes at boot | Read the logs — usually a bad `DB_URL`/`JWT_SECRET` or the database is not ready |
| Container is healthy, port is bound | nginx misconfiguration | `sudo nginx -t` then `sudo systemctl reload nginx` |
| Container absent entirely | Compose stack down | `cd /opt/expense-app && sudo docker compose up -d` |
| `JWT_SECRET must be at least 32 characters` | Secret too short | Fix the `JWT_SECRET` repository secret and redeploy — do not edit `.env` by hand |

## Incident: the application will not start

```bash
sudo docker compose -f /opt/expense-app/compose.yaml logs app | tail -50
```

| Log signature | Meaning | Fix |
| --- | --- | --- |
| `Connection to postgres:5432 refused` | Database not up yet | Check `logs postgres`; the compose healthcheck should gate this — verify `depends_on: condition: service_healthy` survived |
| `FlywayValidateException` | Schema drift vs. migrations | Never edit an applied migration; add a new one |
| `password authentication failed` | `.env` and volume disagree | The volume holds the password from first initialisation; either restore the original `DB_PASSWORD` or reinitialise the volume (destroys data) |
| `Unable to start web server ... Port 8080` | Stale container holding the port | `sudo docker compose down` then `up -d` |

## Incident: the database is unreachable

```bash
sudo docker compose -f /opt/expense-app/compose.yaml logs postgres | tail -50
sudo docker exec -it expense-app-postgres-1 pg_isready -U expense -d expensedb
df -h /                      # a full disk stops Postgres accepting writes
```

If the disk is full, the usual cause is image accumulation:

```bash
sudo docker image prune --all --force --filter until=168h
sudo journalctl --vacuum-time=7d
```

## Incident: disk is filling up

```bash
df -h /
sudo du -sh /var/lib/docker/* | sort -h | tail
```

Docker log rotation is configured (10 MB × 3 per container) by Puppet in
`/etc/docker/daemon.json`. If logs are still growing, confirm that file survived
and that the daemon was restarted after it changed.

## Incident: high latency

```bash
# Application-side metrics
curl -s http://127.0.0.1:8080/actuator/metrics/http.server.requests

# Host pressure
top -bn1 | head -20
sudo docker stats --no-stream
```

t3.small is burstable — sustained CPU exhausts credits and throttles the
instance. Check CloudWatch `CPUCreditBalance`. If it is near zero, the fix is a
larger instance type (`instance_type` variable) or a `t3.*` unlimited mode, not
application tuning.

---

## Routine procedures

### Deploy a new version

Push to `main` and let the pipeline run. **Never** `docker pull` and restart by
hand: the pipeline is the only path that runs the quality gates, and a manual
change is overwritten by the next deploy.

### Restart the application

```bash
cd /opt/expense-app
sudo docker compose restart app          # app only
sudo docker compose up -d --force-recreate   # full stack
```

### View logs

```bash
sudo docker compose -f /opt/expense-app/compose.yaml logs -f app
sudo tail -f /var/log/nginx/expense-app.access.log
sudo tail -f /var/log/nginx/expense-app.error.log
```

### Back up the database

No automated backups exist at this tier — this is the documented gap.

```bash
sudo docker exec expense-app-postgres-1 \
  pg_dump -U expense -Fc expensedb > "expensedb-$(date -u +%Y%m%d).dump"
```

Copy it off the host immediately; a snapshot on the instance does not survive
instance loss.

### Restore the database

```bash
# Stop the app so nothing writes during the restore
sudo docker compose -f /opt/expense-app/compose.yaml stop app

cat expensedb-YYYYMMDD.dump | sudo docker exec -i expense-app-postgres-1 \
  pg_restore -U expense -d expensedb --clean --if-exists

sudo docker compose -f /opt/expense-app/compose.yaml start app
curl -fsS http://127.0.0.1:8080/actuator/health
```

### Rotate the JWT signing secret

1. Update the `JWT_SECRET` repository secret (alphanumeric, ≥ 32 characters).
2. Redeploy.

All existing tokens become invalid immediately — every user must sign in again.
Do this during a quiet window.

### Rotate the database password

The password in the `pgdata` volume was set at first initialisation. Changing
`DB_PASSWORD` alone will lock the app out. Change both:

```bash
sudo docker exec -it expense-app-postgres-1 \
  psql -U expense -d expensedb -c "ALTER USER expense WITH PASSWORD '<new>';"
```

Then update the `DB_PASSWORD` secret and redeploy so `.env` matches.

### Disable demo accounts

Set `SEED_DEMO_USERS=false` and redeploy. Seeding only ever runs on an *empty*
users table, so existing accounts are never overwritten — but the demo accounts
already created must be disabled or deleted directly:

```sql
UPDATE users SET enabled = false WHERE email LIKE '%@enterprise.test';
```

### Enable HTTPS

The nginx vhost has a commented TLS server block ready.

```bash
sudo apt-get install -y certbot python3-certbot-nginx
sudo certbot --nginx -d expenses.example.com
```

Then point DNS at the Elastic IP. Certbot installs a renewal timer
automatically; verify with `sudo systemctl list-timers | grep certbot`.

---

## Escalation

| Condition | Action |
| --- | --- |
| Instance unreachable, SSH and SSM both fail | Check the EC2 console for status-check failures; stop/start (the Elastic IP survives) |
| Data loss or corruption | Restore from a dump; if none exists, this is an unrecoverable data incident — declare it |
| Repeated deploy failures | Read the failing stage log; fix the cause in the repository, never by editing the host |
| Suspected compromise | Revoke the `SSH_PRIVATE_KEY`, rotate `JWT_SECRET` and `DB_PASSWORD`, review `audit_events` and nginx access logs |

## Known gaps

Documented honestly so nobody is surprised during an incident:

- **No automated backups.** Manual `pg_dump` only.
- **Single instance.** Instance failure is a full outage; expect ~5 minutes to redeploy.
- **No alerting.** Prometheus metrics are exposed but nothing scrapes or pages on them.
- **No HTTPS by default.** HTTP until a domain and certificate are configured.
- **SSH open to `0.0.0.0/0`** by default — narrow `ssh_ingress_cidr` for production.
