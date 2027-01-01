# Long UAT round summary: uat-long-2026-11

Dec 31, 2026 · @Brian

## Overview

The long METAR Bronze UAT round ran from Nov 15 to Dec 31, 2026 and ends with no open Pending UAT items: 23 issues were confirmed on live data, 2 were confirmed from the logs, and 10 were carried over to METAR Bronze Parser Enhancements.

| Item | Value |
| --- | --- |
| Round tag | `uat-long-2026-11` |
| Dates | Nov 15 (first run 00:32Z) to Dec 31, 2026 |
| Environment | Dedicated Linux Mint 22.3 box (`uat-mint`), Java 17, systemd user timer |
| Schedule | Every 6 hours at 00:10, 06:10, 12:10 and 18:10 UTC |
| Stations | 161 worldwide METAR stations |
| Branch | `test/uat-worldwide-metar-ingestion` |
| Code migrations | Nov 25, Dec 2, Dec 9, Dec 13, Dec 18 (`be51b3e`), Dec 23 (`c3ff6f8`, 1.35.17-SNAPSHOT) |
| Review cadence | Daily review of new findings; checkpoints on Tuesdays and Fridays |
| Sweep logs | 180 on Dec 29 (119 MB), archived |

The last code migration was Dec 23. The round had 182 runs: 189 were scheduled, 1 was missed on Dec 2 and 6 on Dec 30 and 31 (see Run health).

A run is one scheduled sweep of all 161 stations by the systemd timer (4 per day), not a checkpoint. Each run writes one row to `uat_runs.tsv`. After the 19:10 ET run on Dec 31, the command below prints the total number of runs, then any run that did not ingest all 161 stations (those rows go in Run health):

```zsh
ssh uat-mint "cd ~/Development/Projects/Java/noakweather-engineering-pipeline/logs/uat && \
  tail -n +2 uat_runs.tsv | wc -l; awk -F'\t' 'NR>1 && \$3!=\"161/161\"' uat_runs.tsv"
```

## Run health

Runs completed on schedule throughout the round, normally with 161/161 stations ingested and 0 validation failures. The exceptions and operations events are listed below.

| Date | Event | Effect |
| --- | --- | --- |
| Dec 30 to Dec 31 | Sweeps ran past the 2-hour systemd timeout (`TimeoutStartSec=2h`), starting with the 13:10 ET run on Dec 30, because `noakweather-platform/logs/archive` held 205,535 rolled log4j archive files | 2 runs recorded instead of 8; fixed on Dec 31, rerun by hand at 16:20 ET, and the 19:10 ET run completed; tracked in [#274](https://github.com/bclasky1539/noakweather-engineering-pipeline/issues/274) |
| Dec 28 | One station not ingested in the 18:10Z run (160/161) | Exit code 0 and FAIL 0 |
| Dec 23 | One station not ingested in the 18:10Z run (160/161) | Exit code 0 and FAIL 0 |
| Dec 15 | One validation failure (HKJK) in the 16:05Z run | Digest updated: `new` lists every failure; `failures` and `rescan` commands added |
| Dec 9 | System updates and reboot on the UAT box | None; runs resumed on schedule |
| Dec 4 | Java updated to 17.0.21.1 (no reboot) | None |
| Dec 2 | 13:10 run failed on a DNS failure in `ExecStartPre` | One run missed |
| Nov 24 | S3 DNS `UnknownHostException` in the 00:10Z run | CYYQ, UHPP and UEEE skipped (158/161); exit code 0 and FAIL 0, so the partial ingest was not flagged |

The Nov 24 case is tracked in the Platform Operations project as [#231](https://github.com/bclasky1539/noakweather-engineering-pipeline/issues/231): S3 health check has no retry on transient failures (`UnknownHostException`).

## Issues confirmed and closed

23 issues were confirmed on reports processed after their migration, with the parsed fields correct, nothing left in `unparsedMainBody` or `freeText`, and no digest finding. Newest first.

| Issue | Change | Confirmed | Evidence |
| --- | --- | --- | --- |
| #270 | Single-match handler no longer replaces its value (dual altimeter, second wind) | Dec 29 | MHLC, MHTE: `Q` stored in hPa, `A` group unparsed |
| #223 | `VV///` stored as vertical visibility with no height | Dec 22 | EDQM 210550Z |
| #194 | Sea state group `W../H..` in the main body | Dec 20 | EHJR (`W11/H8`, `W11/H12`, `W11/H15`) |
| #260 | `likelyIMC` uses metre visibility below 5000 m | Dec 20 | VIDP, VABB, LSZH |
| #59 | MKJP ceilometer cloud remark | Dec 20 | MKJP, 8 of 8 reports after the cutover |
| #207 | Bare `M` sky condition | Dec 20 | Watch pattern after the migration |
| #251 | Russian cloud base remark `QBBhhh` | Dec 11 | UEEE |
| #249 | Variable wind direction stored | Dec 11 | YBBN, VTBS, TTPP |
| #242 | RVR in metres (no `FT` suffix) | Dec 11 | ENSB, VIDP, UEEE (900 m = 2953 ft) |
| #241 | Minimum visibility group | Dec 11 | UEEE, VHHH |
| #225 | Significant cloud and cloud direction remarks | Dec 11 | KSEA, KSLC, PTYA |
| #218 | Pressure tendency codes 3 and 8 | Dec 1 | Watch pattern after the migration |
| #193 | QFE and QNH remark groups | Nov 29 | UEEE, UHPP |
| #217 | `preciseDewpoint` key removed | Nov 27 | T-group reports after Nov 25 |
| #211 | Main body parsing continues past an unrecognized token | Nov 27 | KTRK, KGUS, EIDW, MHLC, DNMM forms |
| #198 | Pressure tendency with missing elements | Nov 27 | Watch pattern after the migration |
| #129 | Directional weather with a hyphen or location qualifier | Nov 27 | SKBO, KSLC |
| #89 | Observation program NEXT forms | Nov 24 | CYKG |
| #180 | Truncated temperature and dewpoint rejected | Nov 21 | Watch pattern |
| #104 | ALQDS after weather and `AND ALQDS` | Nov 20 | Watch pattern after the migration |
| #179 | Directional weather direction range | Nov 18 | Watch pattern |
| #118 | Directional weather compass follower | Nov 18 | Watch pattern |
| #106 | Thunderstorm continuation, space-separated | Nov 18 | Watch pattern |

## Issues carried over

10 issues with merged fixes were not observed, or only partly observed, on live data. They moved to METAR Bronze Parser Enhancements with the `bronze-uat-carryover` label and stay in Pending UAT for the next parser UAT round. The Rust rewrite covers ingestion only, so it does not affect these parser fixes.

| Issue | Change | Watch label | State |
| --- | --- | --- | --- |
| #72 | Cloud-type parse failures surfaced instead of discarded | `CI0`, `EMBDD-standalone` (#72 broadened) | Not observed |
| #75 | Icing (ICG) pattern wired | `ICG-bare` (#75 broadened) | Not observed |
| #105 | Except-direction remark (`XCPT`/`XCP`) | `Except-direction` | Not observed |
| #130 | Zero-denominator main-body visibility rejected | `130-zero-denominator-visibility` | Not observed |
| #221 | Temperature kept when dewpoint exceeds temperature | `221-dewpoint-above-temp` | Not observed |
| #229 | Lone `-` in remarks not parsed as weather | `229-lone-intensity` | Not observed |
| #236 | Wind with duplicated unit suffix (`KTKT`) | `236-wind-dup-unit` | Not observed |
| #257 | Negative zero normalized to 0.0 | `257-minus-zero-remarks` | Partial: main body confirmed Dec 20 (UUEE, CYYZ, EDQM, CYHZ, CYOW) |
| #262 | Parse-failure fallback keeps `rawText` and observation time | `262-time-wind-no-space` | Not observed |
| #269 | Bare number no longer stored as the altimeter | To confirm | Not observed |

The watch patterns and rules lines for these issues remain in the scripts, so the next round picks them up without changes.

## Log-based confirmations

\#133 and #146 have no raw-report watch pattern and were closed on Dec 29 from the UAT logs. Across the round, the logs showed no parser WARN or ERROR, no `disabled for the rest of this section` message, and no `Unexpected error parsing METAR data` entry.

| Issue | Change | Evidence |
| --- | --- | --- |
| #133 | Exception-handling policy for the METAR parser | Rejected groups recorded as REJECTED parse issues, with the text kept in `unparsedMainBody` or `freeText`; no unexpected errors |
| #146 | No NPE in remarks handling for a report with no station | No `NullPointerException` in the logs; the no-station case did not occur on live data and is covered by the parser tests |

The logs behind these confirmations are kept in the round archive (see Final steps).

## Findings closed without a fix

Findings caused by the source report, or with acceptable behavior, were recorded as issues, set to Reviewed / No Action and closed as Not planned. From Dec 2 the project workflow closes these as Not planned automatically. Newest first.

| Issue | Finding | Recorded |
| --- | --- | --- |
| #261 | Glued time and wind group | Dec 15 |
| #248 | BGGH reported the present-weather group `DRDSN` | Dec 5 |
| #243 | Corrupt raw report with control characters (KNQI 022356Z) | Dec 2 |
| #226 | Weather begin or end group with a missing time (`MM`) | Nov 21 |
| #220 | Malformed remarks marker (`RMK-...`) not recognized | Nov 18 |
| #216 | FMH-1 obscuration remark (`FG BKN000`) left in `freeText` | Nov 17 |
| #215 | Plain-language precipitation remark (`PCPN VRY LGT`) left in `freeText` | Nov 17 |
| #214 | Local landmark remark (`MONT BELAIR TOP OBSC`) left in `freeText` | Nov 16 |
| #210 | Canadian `LENT` (lenticular) remark left in `freeText` | Nov 16 |
| #209 | Canadian `CONTRAILS` remark left in `freeText` | Nov 16 |
| #199 | Taiwan rainfall amount remark (`RA AMT n.nMM`) left in `freeText` | Nov 15 |

Other findings were resolved without a fix in this round: #182 was closed as a duplicate of #232, #232 moved to METAR Bronze Parser Enhancements, and #55 (TAF trend groups in the METAR main body; 162 variants, 492 occurrences, 40 stations) is parked under TAF Build.

The plain-language remarks rule (Reviewed / No Action) matched 69 variants at 36 stations by Dec 9; the text is kept in `freeText`.

## Notes for Silver

Several Bronze JSON changes in the round affect the Silver schema and Glue mappings (#123). Bronze files written before each migration keep the old shape, so Silver must handle both.

| Field | Change | From | Issue |
| --- | --- | --- | --- |
| `remarks.preciseDewpoint` | Key removed | Nov 25 | #217 |
| `minimumVisibility` | New top-level field (visibility, direction, summary) | Dec 9 | #241 |
| `remarks.ceiling.cloudBase` | New field for `QBBhhh` (metres and feet) | Dec 9 | #251 |
| `remarks.ceiling.ceilometer` | New field (runway, layers, no cloud detected) | Dec 18 | #59 |
| `seaState` | New top-level field (sea temperature, state of sea, wave height) | Dec 18 | #194 |
| `conditions.likelyIMC`, `conditions.likelyVMC` | Values change for metre visibility below 5000 m | Dec 18 | #260 |
| `conditions.pressure` | `Q` value kept when `A` follows; the `A` group stays in `unparsedMainBody` | Dec 23 | #270 |

Other items for Silver:

- Calm wind reported as `00000MPS` is stored with unit `KT`; a possible issue, not yet raised.
- Storing a second main-body altimeter as the secondary altimeter is a possible follow-up to #270.
- Deduplication is tracked in #192.

## Tooling and documentation

The round produced reusable review tooling and Obsidian templates for future UAT rounds (Rust ingestion rewrite, TAF, OpenWeatherMap).

| Item | Purpose |
| --- | --- |
| Findings digest (`wethuat_findings_digest.py`) | Ledger of distinct findings; `new`, `failures` and `rescan` commands |
| Rules file (`wethuat_findings_rules.txt`) | `label\|regex` classification, first match wins, every rule tagged by project (\[UAT\], \[ENH\], \[TAF\], \[OPS\], \[SIL\], \[RNA\]) |
| Discover script watch patterns | One pattern per issue, labelled `(pending UAT)` or `(closed)` |
| Watch check script | Match counts per pattern, newest examples first, optional label filter |
| `npuatsync`, `nuatfind`, `nuatjson` | Sync raw reports from S3 by day; find a report and its speed-layer JSON |
| Review aliases (`npuats`, `npuatn`, `npuata`, `npuatmark`, `npuatjrn`, `npuatrules`) | Run summary, findings, ledger, review mark, journal, rules |
| Obsidian templates | Daily Review, Checkpoint Review and Log Archive (Templater) |
| GitHub workflow | Reviewed / No Action closed as Not planned; issue status synced with the project board; `bronze-uat-carryover` label |

## Final steps and sign-off

The round closed with the final archive on Dec 31, made after the last run (19:10 ET). An interim archive of all 180 sweep logs, the run summary, the findings ledger, the rules file and the digest script was made on Dec 29 and is stored on the UAT box, on the Mac (`noakweather-engineering-pipeline_documentation/uat-archives/`) and in S3 (`uat-archive/`).

The final archive (`uat-long-2026-11-logs-2026-12-31.tar.gz`, 7.8 MB) holds 185 sweep logs from Nov 15 19:10 ET onward, with the run summary, the findings ledger, the rules file and the digest script; the box, Mac and S3 copies match (SHA-256 checked). The 45-day retention had already removed the first logs of the round by Dec 31, so the Dec 29 archive is kept as well: it holds the logs from the first run (Nov 14 19:32 ET). Together the two archives cover every run of the round.

- [x] Dec 30: UAT round tooling added to `scripts/uat/` (PR #273, merged)
  - Watch pattern statuses moved from the regexes into the labels; `(closed)` labels for #59, #194, #223, #260 and #270; `(bronze-uat-carryover)` labels for the 10 carried-over issues; duplicate `92-bare-cloud-type` removed
  - Plain-language rule fixed: its empty alternatives matched every `freeText` finding
  - Findings digest script added, with two regular expressions simplified and `cmd_update` split for SonarCloud (identical ledger output)
  - Sweep runner, status script, systemd units, review helpers, watch check script and README added; environment values moved to an env file
- [x] Copy the findings digest script into `scripts/uat/`
- [x] Dec 31: migration to the UAT box between sweeps (merge `main` into `test/uat-worldwide-metar-ingestion`, pull on the box, fixed rules file copied to `~/bin`)
- [x] Dec 31: final log archive after the 19:10 ET run, copied to the Mac and S3
- [x] Decide whether the UAT timer keeps running or stops after Dec 31
- [x] Record the final run count and any runs with ingestion below 161/161
- [x] Confirm the #207 closing comment is posted

Sign-off: METAR Bronze parser UAT for `uat-long-2026-11` is complete, with no regressions found on deployed code. Remaining verification continues under METAR Bronze Parser Enhancements.
