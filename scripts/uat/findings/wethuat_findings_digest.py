#!/usr/bin/env python3
"""
UAT findings digest for the long METAR UAT round.

Reads the per-run sweep logs written by scripts/uat/wethuat_metar_ingest.sh
(logs/uat/uat_ingest_*.log), extracts every WARNING/ERROR line reported by
analyze_bronze_station.py. It keeps a running ledger of DISTINCT findings,
so that review covers each kind of finding once instead of once per station
per run.

A finding signature is the warning category plus the quoted content with
every run of digits replaced by 'n'. For example,
    'MT OBSC QFE752/1003'  ->  'MT OBSC QFEn/n'
so the same remark with different values counts as one finding.

Triage decisions are kept in a rules file (default: wethuat_findings_rules.txt
next to this script, or the path in $UAT_FINDINGS_RULES). Each line is
    label|regex
matched against "<category>: <content>". For warnings without content (for
example "No pressure reported") the station is appended, as
"<category>: [STATION]", so rules can name stations. Findings that match a rule are
summarized by label; only unmatched findings are listed in detail. Lines
starting with "# " (hash and space) are comments, so a label may begin with
an issue number such as "#55".

Validation failures (FAILURE lines) are handled differently from warnings:
every occurrence is recorded, and "new" lists every failure since the review
mark, regardless of whether its signature was seen before and regardless of whether
a rule matches it. A failure is never hidden by deduplication or by a rule.

Commands (LOG_DIR defaults to ./logs/uat):
    update   [LOG_DIR]   Process sweep logs not yet seen and update the ledger.
    new      [LOG_DIR]   Show findings first seen after the last review mark,
                         and every failure since the mark.
    mark     [LOG_DIR]   Set the review mark to the most recent processed log.
    all      [LOG_DIR]   Show the whole ledger, most frequent first.
    failures [LOG_DIR]   Show every recorded failure occurrence.
    rescan   [LOG_DIR]   Rebuild the ledger from all sweep logs present
                         (keeps the review mark; a backup of the old ledger is
                         written next to it first).

The ledger is stored as LOG_DIR/findings_ledger.json. Nothing about the
environment (bucket, paths, credentials) is hardcoded.
"""

import json
import os
import re
import sys
from pathlib import Path

LOG_GLOB = "uat_ingest_*.log"
LEDGER_NAME = "findings_ledger.json"

STATION_RE = re.compile(r"^=== UAT Validation: (\S+) \(([^)]*)\) ===")
RAW_KEY_RE = re.compile(r"validating most recent \((bronze/raw-data/\S+)\)")
STORED_RE = re.compile(r"Dual storage complete for (\S+): text=(bronze/raw-data/[^,\s]+)")
# The validator writes "FAILURE:"; "FAIL:" is accepted as well.
# No "\s*" before the message group: the message is stripped in parse_log instead,
# so the pattern has no overlapping quantifiers (no super-linear backtracking).
FINDING_RE = re.compile(r"^\s+(WARNING|ERROR|FAILURE|FAIL):(.*)$")
FAILURE_LEVELS = ("FAILURE", "FAIL")
MAX_OCCURRENCES = 500
MAX_STATIONS = 20


def load_ledger(path):
    if path.exists():
        return json.loads(path.read_text())
    return {"processed": [], "review_mark": "", "findings": {}}


def save_ledger(path, ledger):
    tmp = path.with_suffix(".json.tmp")
    tmp.write_text(json.dumps(ledger, indent=2, sort_keys=True))
    tmp.replace(path)


def split_quoted(message):
    """Split "<category>: '<content>'" at the first colon followed by quoted content.

    Returns (category, content), or None when the message has no quoted content.
    Done with string methods rather than a regular expression, to avoid
    super-linear backtracking on long lines.
    """
    start = 0
    while (i := message.find(":", start)) != -1:
        rest = message[i + 1:].strip()
        if len(rest) >= 2 and rest[0] == "'" and rest[-1] == "'":
            return message[:i], rest[1:-1]
        start = i + 1
    return None


def signature(level, message):
    quoted = split_quoted(message)
    if quoted:
        category, content = quoted[0].strip(), quoted[1]
    else:
        category, content = message.strip(), ""
    normalized = re.sub(r"\d+", "n", content)
    return f"{level} | {category} | {normalized}", category, content


def rules_path():
    env = os.environ.get("UAT_FINDINGS_RULES")
    return Path(env) if env else Path(__file__).with_name("wethuat_findings_rules.txt")


def load_rules():
    path = rules_path()
    rules = []
    if not path.exists():
        return rules
    for n, line in enumerate(path.read_text().splitlines(), 1):
        line = line.strip()
        # A comment is "#" followed by a space (or a bare "#"), so that labels
        # may start with an issue number such as "#55".
        if not line or line == "#" or line.startswith("# "):
            continue
        if "|" not in line:
            print(f"WARNING: rules line {n} has no '|', ignored: {line}", file=sys.stderr)
            continue
        label, regex = line.split("|", 1)
        try:
            rules.append((label.strip(), re.compile(regex)))
        except re.error as e:
            print(f"WARNING: rules line {n} has a bad regex ({e}), ignored: {line}", file=sys.stderr)
    return rules


def classify(f, rules):
    text = f"{f['category']}: {f['example_content']}"
    if not f["example_content"]:
        text += f" [{f['example_station']}]"
    for label, rx in rules:
        if rx.search(text):
            return label
    return None


def parse_log(path):
    station, raw_key = None, None
    stored = {}
    for line in path.read_text(errors="replace").splitlines():
        m = STORED_RE.search(line)
        if m:
            stored[m.group(1)] = m.group(2)
            continue
        m = STATION_RE.match(line)
        if m:
            station, raw_key = m.group(1), None
            continue
        if station is None:
            continue
        m = RAW_KEY_RE.search(line)
        if m:
            raw_key = m.group(1)
            continue
        m = FINDING_RE.match(line)
        if m:
            yield station, raw_key or stored.get(station), m.group(1), m.group(2).strip()
            continue
        if line.startswith("UAT_RESULT:"):
            station, raw_key = None, None


def unprocessed_logs(log_dir, ledger):
    """Return the finished sweep logs not yet in the ledger, and how many were skipped.

    A log from a sweep that is still running is skipped: a finished sweep log
    ends with its summary block, which contains a "Full log:" line.
    """
    processed = set(ledger["processed"])
    candidates = sorted(p for p in log_dir.glob(LOG_GLOB) if p.name not in processed)
    logs = [p for p in candidates if "Full log:" in p.read_text(errors="replace")]
    return logs, len(candidates) - len(logs)


def record_finding(ledger, run, station, raw_key, level, message):
    """Add one finding occurrence to the ledger. Returns True for a new distinct finding."""
    sig, category, content = signature(level, message)
    if not content:
        # Content-less warnings (for example "No pressure reported")
        # are kept per station, so a new station shows up as a new
        # finding and rules can name the stations they cover.
        sig = f"{sig} | station={station}"
    f = ledger["findings"].get(sig)
    is_new = f is None
    if is_new:
        f = ledger["findings"][sig] = {
            "level": level,
            "category": category,
            "first_seen": run,
            "last_seen": run,
            "count": 0,
            "stations": [],
            "example_station": station,
            "example_content": content,
            "example_raw_key": raw_key or "",
        }
    f["count"] += 1
    f["last_seen"] = max(f["last_seen"], run)
    if level in FAILURE_LEVELS:
        # Every failure occurrence is kept, so a failure is listed even
        # when its signature was seen before.
        occ = f.setdefault("occurrences", [])
        if len(occ) < MAX_OCCURRENCES:
            occ.append({"run": run, "station": station, "raw_key": raw_key or ""})
    if station not in f["stations"] and len(f["stations"]) < MAX_STATIONS:
        f["stations"].append(station)
    return is_new


def cmd_update(log_dir, ledger):
    logs, skipped = unprocessed_logs(log_dir, ledger)
    if skipped:
        print(f"Skipped {skipped} log(s) without a summary block (sweep still running or cut short).")
    new_count = 0
    for log in logs:
        for station, raw_key, level, message in parse_log(log):
            if record_finding(ledger, log.stem, station, raw_key, level, message):
                new_count += 1
        ledger["processed"].append(log.name)
    print(f"Processed {len(logs)} new log(s); {new_count} new distinct finding(s); "
          f"{len(ledger['findings'])} in ledger.")


def print_findings(items):
    if not items:
        print("No findings.")
        return
    for i, (sig, f) in enumerate(items, 1):
        print(f"[{i}] {f['level']}: {f['category']}")
        print(f"    content : '{f['example_content']}'")
        pattern = sig.split(" | ", 2)[2].lstrip(" |")
        print(f"    pattern : {pattern or '(none)'}")
        print(f"    seen    : {f['count']}x, first {f['first_seen']}, last {f['last_seen']}")
        print(f"    stations: {', '.join(f['stations'])}")
        if f["example_raw_key"]:
            print(f"    raw     : {f['example_raw_key']}")
        print()


def print_rule_summary(groups, title):
    if not groups:
        return
    print(title)
    for label in sorted(groups):
        fs = groups[label]
        stations = sorted({st for f in fs for st in f["stations"]})
        seen = sum(f["count"] for f in fs)
        print(f"  {label}: {len(fs)} variant(s), seen {seen}x, stations {', '.join(stations)}")
    print()


def split_by_rules(items, rules):
    groups, unmatched = {}, []
    for sig, f in items:
        label = classify(f, rules)
        if label is None:
            unmatched.append((sig, f))
        else:
            groups.setdefault(label, []).append(f)
    return groups, unmatched


def cmd_new(ledger):
    mark = ledger["review_mark"]
    items = sorted(
        ((s, f) for s, f in ledger["findings"].items() if f["first_seen"] > mark),
        key=lambda kv: (kv[1]["first_seen"], kv[0]),
    )
    groups, unmatched = split_by_rules(items, load_rules())
    print(f"Findings first seen after review mark '{mark or '(none)'}': {len(items)} "
          f"({len(unmatched)} unmatched, {len(items) - len(unmatched)} matched by rules)\n")
    print_rule_summary(groups, "New variants of known findings (matched by rules):")
    if unmatched:
        print("Unmatched findings (to triage):\n")
    print_findings(unmatched)
    print_failures(failure_occurrences(ledger, mark),
                   "Failures since review mark (always listed, never matched by rules):")


def failure_occurrences(ledger, after=""):
    rows = []
    for f in ledger["findings"].values():
        if f["level"] not in FAILURE_LEVELS:
            continue
        for o in f.get("occurrences", []):
            if o["run"] > after:
                rows.append((o["run"], o["station"], f["category"], o["raw_key"]))
    return sorted(rows)


def print_failures(rows, title):
    print(title)
    if not rows:
        print("  None.\n")
        return
    for run, station, category, raw_key in rows:
        print(f"  {run}  {station}  {category}")
        if raw_key:
            print(f"      raw: {raw_key}")
    print()


def cmd_failures(ledger):
    print_failures(failure_occurrences(ledger), "All recorded failures:")


def cmd_rescan(log_dir, ledger, ledger_path):
    if ledger_path.exists():
        backup = ledger_path.with_suffix(".json.bak")
        backup.write_text(ledger_path.read_text())
        print(f"Backup of the previous ledger written to {backup}.")
    mark = ledger.get("review_mark", "")
    ledger.clear()
    ledger.update({"processed": [], "review_mark": mark, "findings": {}})
    cmd_update(log_dir, ledger)


def cmd_mark(ledger):
    if not ledger["processed"]:
        print("No processed logs yet; review mark unchanged.")
        return False
    ledger["review_mark"] = max(Path(p).stem for p in ledger["processed"])
    print(f"Review mark set to {ledger['review_mark']}.")
    return True


def cmd_all(ledger):
    items = sorted(ledger["findings"].items(),
                   key=lambda kv: (-kv[1]["count"], kv[0]))
    groups, unmatched = split_by_rules(items, load_rules())
    print(f"Ledger: {len(items)} distinct finding(s), {len(unmatched)} unmatched by rules\n")
    print_rule_summary(groups, "Known findings (matched by rules):")
    if unmatched:
        print("Unmatched findings:\n")
    print_findings(unmatched)


def main(argv):
    if len(argv) < 2 or argv[1] not in ("update", "new", "mark", "all", "failures", "rescan"):
        print(__doc__)
        return 2
    command = argv[1]
    log_dir = Path(argv[2]) if len(argv) > 2 else Path("logs/uat")
    if not log_dir.is_dir():
        print(f"ERROR: log directory not found: {log_dir}", file=sys.stderr)
        return 1
    ledger_path = log_dir / LEDGER_NAME
    ledger = load_ledger(ledger_path)

    if command == "update":
        cmd_update(log_dir, ledger)
        save_ledger(ledger_path, ledger)
    elif command == "new":
        cmd_new(ledger)
    elif command == "mark":
        if cmd_mark(ledger):
            save_ledger(ledger_path, ledger)
    elif command == "failures":
        cmd_failures(ledger)
    elif command == "rescan":
        cmd_rescan(log_dir, ledger, ledger_path)
        save_ledger(ledger_path, ledger)
    else:
        cmd_all(ledger)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
