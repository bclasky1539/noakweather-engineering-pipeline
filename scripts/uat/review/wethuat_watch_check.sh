#!/usr/bin/env bash
# Runs every watch pattern from the discovery script's PATTERNS array against a
# local copy of Bronze raw reports, and prints a match count plus a few example
# reports for each pattern. Used at UAT checkpoints to see which Pending UAT
# issues have been exercised by live data.
#
# Examples are the newest matching reports first (report lines start with
# YYYY/MM/DD HH:MM, so a reverse text sort is newest first), with duplicates
# removed (a stale report stored again in later runs is shown once).
#
# Usage: wethuat_watch_check.sh <discover-script> <raw-dir> [examples-per-pattern] [label-filter]
#   e.g. wethuat_watch_check.sh scripts/uat/wethuat_discover_stations.sh /tmp/uat-raw 20 257-minus-zero

set -uo pipefail

script="${1:?usage: $0 <discover-script> <raw-dir> [examples] [label-filter]}"
raw="${2:?usage: $0 <discover-script> <raw-dir> [examples] [label-filter]}"
n="${3:-3}"
filter="${4:-}"

[[ -f "$script" ]] || { echo "ERROR: not found: $script" >&2; exit 1; }
[[ -d "$raw" ]] || { echo "ERROR: not a directory: $raw" >&2; exit 1; }

# Load only the PATTERNS array definition; bash itself removes the escaping.
eval "$(sed -n '/^declare -a PATTERNS=(/,/^)/p' "$script")"

for p in "${PATTERNS[@]}"; do
  label="${p%%|*}"
  rx="${p#*|}"
  [[ -n "$filter" && "$label" != *"$filter"* ]] && continue
  count=$(grep -rlE -- "$rx" "$raw" 2>/dev/null | wc -l | tr -d ' ')
  printf '%-60s %6s\n' "$label" "$count"
  if [[ "$count" -gt 0 ]] && [[ "$n" -gt 0 ]]; then
    grep -rhE -- "$rx" "$raw" 2>/dev/null | sort -ru | head -n "$n" | sed 's/^/      /'
  fi
done
