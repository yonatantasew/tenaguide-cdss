# Cloud (AWS) & On-Premises (FMoH Data Center) Deployment & Migration Runbook

## 1. Target Topology
- **Compute:** Ubuntu 24.04 LTS (AWS EC2 `t3.small` or FMoH on-prem VM) running Docker Engine + Docker Compose v2.
- **Reverse Proxy:** Nginx (`deploy/nginx.conf`) with TLS (Let's Encrypt / internal FMoH CA) and `proxy_buffering off` on `/v1/ask/stream` for low-latency SSE.
- **Data Tier:**
  - `django-oppia`: Managed RDS MySQL/PostgreSQL (AWS) or local MySQL 8.0 / PostgreSQL 17 (on-prem).
  - Media & Course Packages: S3 bucket (AWS) or mounted `/media` + `/upload` volume (on-prem).
- **Observability:** `/health` liveness probe, `/metrics` Prometheus scrape endpoint, and CloudWatch/Sentry latency & error-rate alerts.

## 2. AWS Provisioning Checklist (Least-Privilege)
1. Enable AWS Budgets alert ($5 / $15 / $30 thresholds).
2. Create IAM Role for EC2 with `s3:PutObject`, `s3:GetObject`, `s3:ListBucket` scoped strictly to the backup/media bucket.
3. Security Group: allow `80/443` from `0.0.0.0/0` (or FMoH VPN CIDR), `22` restricted to admin IP, RDS `3306`/`5432` restricted to EC2 Security Group only.

## 3. Cloud <-> FMoH Data Center Migration Steps
1. **Freeze writes / maintenance banner** on source `django-oppia` and `cdss-api`.
2. **Create verified backup:**
   ```bash
   ./deploy/backup_restore.sh backup django-oppia-db-1 oppiauser "$DB_PASS" oppia my-lmh-backups
   ```
3. **Transfer & verify checksum on target host:**
   ```bash
   ./deploy/backup_restore.sh verify ./backups/oppia_<TIMESTAMP>.tar.gz
   ```
4. **Restore & migrate on target:**
   - Start target DB container, restore SQL dump, run `python manage.py migrate --check`.
   - Start `docker compose -f deploy/docker-compose.prod.yml up -d --build`.
5. **Smoke checks before DNS cutover:**
   - `curl -sf http://localhost:8088/health` -> `status: ok`
   - `curl -sf http://localhost:8088/metrics` -> `cdss_requests_total`
   - Test one `/v1/ask` urgent referral query + one OppiaMobile course download.
6. **Rollback plan:** Keep source host warm (read-only) for 24h; if smoke checks fail, revert DNS A-record and lift maintenance banner on source.
