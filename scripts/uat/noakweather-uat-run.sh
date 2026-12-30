#!/usr/bin/env bash
# Runs one UAT METAR ingestion sweep, appends a one-line summary to
# logs/uat/uat_runs.tsv, removes sweep logs older than the retention period,
# then updates the findings ledger (findings/wethuat_findings_digest.py).
# Called by the noakweather-uat systemd user timer; safe to run by hand.
#
# Installed on the UAT box as ~/bin/noakweather-uat-run.sh. Environment values
# come from ~/.config/noakweather-uat.env (see noakweather-uat.env.example),
# which systemd loads through EnvironmentFile. Nothing environment-specific is
# hardcoded here.

set -uo pipefail

: "${S3_BUCKET:?S3_BUCKET is not set (see noakweather-uat.env.example)}"
REPO="${UAT_REPO_DIR:-$HOME/Development/Projects/Java/noakweather-engineering-pipeline}"
UAT_LOG_DIR="$REPO/logs/uat"
SUMMARY="$UAT_LOG_DIR/uat_runs.tsv"
RETENTION_DAYS="${UAT_LOG_RETENTION_DAYS:-60}"
DIGEST="${UAT_DIGEST:-$HOME/bin/wethuat_findings_digest.py}"

# systemd provides an almost empty environment, so set everything explicitly.
export PATH="${UAT_PYTHON_BIN:+$UAT_PYTHON_BIN:}/usr/local/bin:/usr/bin:/bin"
export NOAKWEATHER_LOG_DIR="$REPO/noakweather-platform/logs"
export S3_BUCKET
export AWS_REGION="${AWS_REGION:-us-east-1}"

mkdir -p "$UAT_LOG_DIR" "$NOAKWEATHER_LOG_DIR"
cd "$REPO" || exit 1

started=$(date -u +%Y-%m-%dT%H:%MZ)
commit=$(git rev-parse --short HEAD)

out=$(scripts/uat/wethuat_metar_ingest.sh 2>&1)
rc=$?
printf '%s\n' "$out"

ingest=$(grep -oE 'Ingestion: +[0-9]+/[0-9]+' <<<"$out" | grep -oE '[0-9]+/[0-9]+' | tail -1)
pass=$(grep -oE 'PASS: [0-9]+' <<<"$out" | grep -oE '[0-9]+' | tail -1)
warn=$(grep -oE 'WARN: [0-9]+' <<<"$out" | grep -oE '[0-9]+' | tail -1)
fail=$(grep -oE 'FAIL: [0-9]+' <<<"$out" | grep -oE '[0-9]+' | tail -1)
log=$(grep -oE 'uat_ingest_[0-9_]+\.log' <<<"$out" | tail -1)

if [[ ! -f "$SUMMARY" ]]; then
  printf 'start_utc\tcommit\tingest\tpass\twarn\tfail\texit\tlog\n' > "$SUMMARY"
fi
printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
  "$started" "$commit" "${ingest:-?}" "${pass:-?}" "${warn:-?}" "${fail:-?}" "$rc" "${log:-?}" \
  >> "$SUMMARY"

find "$UAT_LOG_DIR" -maxdepth 1 -name 'uat_ingest_*.log' -mtime +"$RETENTION_DAYS" -delete

python3 "$DIGEST" update "$UAT_LOG_DIR"

exit "$rc"
