# UAT tooling

Scripts used to run and review a long METAR UAT round: a dedicated box runs an ingestion sweep every 6 hours, and the results are reviewed daily and at checkpoints from a workstation. The first round to use this tooling was `uat-long-2026-11` (Nov 15 to Dec 31, 2026).

No environment values (bucket, credentials, host addresses) are stored in this folder. They are set in an environment file on the UAT box and in shell variables on the workstation.

## Contents

| Path | Runs on | Purpose |
| --- | --- | --- |
| `wethuat_metar_ingest.sh` | UAT box | One ingestion sweep over the UAT station list, with validation per station |
| `noakweather-uat-run.sh` | UAT box | Timer entry point: runs the sweep, appends to `logs/uat/uat_runs.tsv`, removes old sweep logs, updates the findings ledger |
| `uat-status` | UAT box | Last runs from `uat_runs.tsv` and the next timer run |
| `noakweather-uat.env.example` | UAT box | Template for `~/.config/noakweather-uat.env` |
| `systemd/noakweather-uat.service`, `systemd/noakweather-uat.timer` | UAT box | systemd user units; the timer runs at 00:10, 06:10, 12:10 and 18:10 UTC |
| `findings/wethuat_findings_digest.py` | UAT box | Ledger of distinct findings from the sweep logs (`update`, `new`, `mark`, `all`, `failures`, `rescan`) |
| `findings/wethuat_findings_rules.txt` | UAT box | Triage rules, `label\|regex`, first match wins, labels tagged by project |
| `wethuat_discover_stations.sh` | Workstation | Watch patterns, one per issue; also searches the worldwide METAR snapshot for candidate stations |
| `review/wethuat_watch_check.sh` | Workstation | Match counts and newest examples for each watch pattern against local raw reports |
| `review/uat_review.zsh` | Workstation | Review helpers: `npuats`, `npuatn`, `npuata`, `npuatmark`, `npuatfail`, `npuatjrn`, `npuatrules`, `npuattsv`, `npuatsync`, `nuatfind`, `nuatjson`, `nuatmigr` |

The validator called by the sweep is `glue-jobs/tools/analyze_bronze_station.py`.

## Setting up the UAT box

1. Clone the repository and check out the UAT branch (for example `test/uat-worldwide-metar-ingestion`).
2. Copy the box scripts into `~/bin` and make them executable:
   ```bash
   cp scripts/uat/noakweather-uat-run.sh scripts/uat/uat-status ~/bin/
   cp scripts/uat/findings/wethuat_findings_digest.py scripts/uat/findings/wethuat_findings_rules.txt ~/bin/
   chmod +x ~/bin/noakweather-uat-run.sh ~/bin/uat-status
   ```
3. Create the environment file from the template and fill in the bucket and the Python directory:
   ```bash
   mkdir -p ~/.config
   cp scripts/uat/noakweather-uat.env.example ~/.config/noakweather-uat.env
   chmod 600 ~/.config/noakweather-uat.env
   ```
4. Install and start the timer, and keep user services running without a login session:
   ```bash
   mkdir -p ~/.config/systemd/user
   cp scripts/uat/systemd/noakweather-uat.* ~/.config/systemd/user/
   systemctl --user daemon-reload
   systemctl --user enable --now noakweather-uat.timer
   loginctl enable-linger "$USER"
   ```
5. Check the next scheduled run with `~/bin/uat-status`.

The rules file is edited on the box during a round (`npuatrules`). Copy it back into `findings/` at the end of the round.

## Setting up the workstation

Set the variables and source the helpers from the shell start-up file (zsh on macOS):

```zsh
export UAT_HOST=uat-mint
export NOAK_BUCKET=<bronze bucket name>
source <repo>/scripts/uat/review/uat_review.zsh
```

`UAT_REPO_DIR`, `UAT_RAW_DIR` (default `/tmp/uat-raw`) and `UAT_JSON_DIR` (default `/tmp/uat-speed-layer`) can be set as well.

## Daily review

1. `npuatjrn`: the latest run shows `Finished`.
2. `npuats`: ingestion is 161/161 and FAIL is 0 for every run; the commit is the expected deployment.
3. `npuatn`: new findings since the review mark, and every failure since the mark.
4. For each unmatched finding: fetch the raw report, check the parsed fields with `jq '...' "$(nuatfind 'STID DDHHMMZ')"`, and decide (new issue, comment on an issue, or Reviewed / No Action).
5. `npuatrules`: add a rules line for each triaged family.
6. `npuatn` again: 0 unmatched.
7. `npuatmark`: set the review mark.

## Checkpoint

1. `npuatsync YYYY-MM-DD` from the previous checkpoint date.
2. Run the watch check, filtered to the issues under review:
   ```zsh
   bash scripts/uat/review/wethuat_watch_check.sh scripts/uat/wethuat_discover_stations.sh "$UAT_RAW_DIR" 10 '<label>'
   ```
3. For each issue: find the cutover (the first report processed after the migration), check the parsed fields on single reports and in bulk, and post the comment (confirmed, partial, or not yet seen).
4. Update the pattern's status in `wethuat_discover_stations.sh`.

## Watch pattern labels

Each entry in `PATTERNS` is `"label (status)|regex"`. The status belongs in the label, before the `|`: anything after the `|` is part of the regex. Statuses in use: `(pending UAT)`, `(closed)`, `(bronze-uat-carryover)`, `(Reviewed / No Action)`.

## End of round

1. Archive `logs/uat` (sweep logs, `uat_runs.tsv`, findings ledger) with the rules file and the digest script, before the oldest logs reach the retention limit and again after the last run.
2. Copy the rules file from the box into `findings/`.
3. Write the round summary in `docs/uat/`.

Review notes for each round are kept outside the repository (Obsidian templates for the daily review, checkpoint review and log archive).
