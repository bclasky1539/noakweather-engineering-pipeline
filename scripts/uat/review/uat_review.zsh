# UAT review helpers for the noakweather pipeline (zsh, macOS).
#
# Source this file from ~/.zshrc or an oh-my-zsh custom file:
#   source <repo>/scripts/uat/review/uat_review.zsh
#
# Settings (set these before sourcing; nothing environment-specific is hardcoded):
#   UAT_HOST       ssh host of the UAT box                  (default: uat-mint)
#   UAT_REPO_DIR   repository path on the UAT box           (default: ~/Development/Projects/Java/noakweather-engineering-pipeline)
#   NOAK_BUCKET    S3 bucket holding the Bronze layer        (required for npuatsync and nuatjson)
#   UAT_RAW_DIR    local copy of the raw reports            (default: /tmp/uat-raw)
#   UAT_JSON_DIR   local copy of speed-layer JSON           (default: /tmp/uat-speed-layer)

: ${UAT_HOST:=uat-mint}
: ${UAT_REPO_DIR:='~/Development/Projects/Java/noakweather-engineering-pipeline'}
: ${UAT_RAW_DIR:=/tmp/uat-raw}
: ${UAT_JSON_DIR:=/tmp/uat-speed-layer}

_uat_need_bucket() {
  [[ -n "$NOAK_BUCKET" ]] || { echo "Set NOAK_BUCKET to the S3 bucket name first." >&2; return 1; }
}

# ---- Daily review (run on the UAT box over ssh) ---------------------------------------

_uat_digest() { ssh "$UAT_HOST" "cd $UAT_REPO_DIR && python3 ~/bin/wethuat_findings_digest.py $1 logs/uat"; }

npuats()     { ssh "$UAT_HOST" 'bin/uat-status'; }                                   # run summary and next timer run
npuattsv()   { ssh "$UAT_HOST" "cd $UAT_REPO_DIR && tail -8 logs/uat/uat_runs.tsv"; }  # raw run summary rows
npuatjrn()   { ssh "$UAT_HOST" 'journalctl --user -u noakweather-uat -n 3 --no-pager'; } # service journal
npuatn()     { _uat_digest new; }       # findings since the review mark, and every failure since the mark
npuata()     { _uat_digest all; }       # whole findings ledger
npuatmark()  { _uat_digest mark; }      # set the review mark to the latest processed log
npuatfail()  { _uat_digest failures; }  # every recorded failure
npuatrules() { ssh -t "$UAT_HOST" 'nano ~/bin/wethuat_findings_rules.txt'; }         # edit the rules file

# ---- Raw reports and speed-layer JSON (local, from S3) --------------------------------

# Sync Bronze raw METAR reports from S3 to $UAT_RAW_DIR, one day at a time,
# from a start date (YYYY-MM-DD) up to and including today.
# Usage: npuatsync 2026-11-27
npuatsync() {
  _uat_need_bucket || return 1
  local d="$1"
  if [[ -z "$d" ]] || ! date -j -f %F "$d" +%F >/dev/null 2>&1; then
    echo "Usage: npuatsync YYYY-MM-DD   (start date, synced up to today)" >&2
    return 1
  fi
  local end ymd
  end=$(date -v+1d +%F)
  if [[ ! "$d" < "$end" ]]; then
    echo "Start date $d is after today" >&2
    return 1
  fi
  while [[ "$d" < "$end" ]]; do
    ymd=$(date -j -f %F "$d" +%Y/%m/%d)
    echo "$ymd"
    aws s3 sync "s3://$NOAK_BUCKET/bronze/raw-data/noaa/metar/$ymd" "$UAT_RAW_DIR/$ymd" --quiet
    d=$(date -j -v+1d -f %F "$d" +%F)
  done
}

# Fetch a report's speed-layer JSON to $UAT_JSON_DIR and print the local path.
# Usage: nuatjson ENGM_20261204_1812
nuatjson() {
  setopt localoptions pipefail
  _uat_need_bucket || return 1
  local p=$1 d=${1#*_}; d=${d:0:8}
  local dir="${d:0:4}/${d:4:2}/${d:6:2}"
  mkdir -p "$UAT_JSON_DIR/$dir"
  aws s3 cp "s3://$NOAK_BUCKET/bronze/speed-layer/noaa/metar/$dir/$p.json" - | jq . > "$UAT_JSON_DIR/$dir/$p.json" \
    && echo "$UAT_JSON_DIR/$dir/$p.json"
}

# Find a raw report in $UAT_RAW_DIR by any unique text and fetch its speed-layer JSON.
# The file stem is printed to stderr, the JSON path to stdout.
# Usage: jq '{rawText}' "$(nuatfind 'ENGM 041750Z')"
nuatfind() {
  local f name
  f=$(grep -rl -- "$1" "$UAT_RAW_DIR" | sort | tail -n 1)
  [[ -z "$f" ]] && { echo "No raw report in $UAT_RAW_DIR contains: $1" >&2; return 1; }
  name=$(basename "$f" .txt)
  echo "== $name" >&2
  nuatjson "$name"
}

# ---- Migrations ------------------------------------------------------------------------

# Show the UAT box's commit and the commits on origin/main that it does not have yet.
nuatmigr() {
  local base
  base=$(ssh "$UAT_HOST" "cd $UAT_REPO_DIR && git rev-parse --short HEAD") || { echo "Could not read the UAT box's commit"; return 1; }
  echo "UAT box is on $base"
  git fetch origin && git log --oneline "$base"..origin/main
}
