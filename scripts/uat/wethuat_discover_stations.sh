#!/usr/bin/env bash
# ============================================================================
# UAT discovery tool for checking of tokens existing in data
#
# wethuat_discover_stations.sh
#
# One-off discovery tool (NOT part of the pipeline or the UAT sweep itself).
# Downloads the current worldwide METAR bulk snapshot from aviationweather.gov
# and greps it for token patterns tied to issues currently Pending UAT.
# Output is a list of candidate station IDs + their raw METAR line, for
# manual review before adding any of them to the UAT station list in
# wethuat_metar_ingest.sh.
#
# Update the PATTERNS array below each UAT round to match whatever issues
# are currently open and need fresh live confirmation.
#
# Usage: ./scripts/uat/wethuat_discover_stations.sh
# ============================================================================

REPO_ROOT="$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)" || exit 1
cd "$REPO_ROOT" || exit 1

BULK_URL="https://aviationweather.gov/data/cache/metars.cache.csv.gz"
WORKDIR="./uat-discovery/METAR/"
BULK_FILE="${WORKDIR}metars.cache-$(date +%Y%m%d-%H%M%S).csv"

mkdir -p "${WORKDIR}"

echo "Fetching bulk METAR snapshot..."
if ! curl -sS "${BULK_URL}" -o "${BULK_FILE}.gz"; then
    echo "ERROR: failed to download bulk snapshot" >&2
    exit 1
fi
gunzip "${BULK_FILE}.gz"

echo "Snapshot saved: ${BULK_FILE}"
echo ""

# "PRESFR-PRESRR (#74)|PRESFR|PRESRR"
# "Chained-begin-end-weather (#73)|\b(TS|RA|SN|DZ|SG|IC|PL|GR|GS|UP|BR|FG|FU|VA|DU|SA|HZ|PY|FZ|MI|PR|BC|DR|BL|SH)[A-Z]{0,2}[BE][0-9]{2,4}([BE][0-9]{2,4})+\b"
# "ALQDS-thunderstorm-location (#99)|(?:TS|CB|TCU|ACC|CBMAM|VIRGA)\s+ALQDS"
# "ICG-with-qualifier (#75)|ICG [A-Z]{4} [A-Z]{2}"
# "ICG-without-qualifier (#75)|ICG"
# "CI0-zero-okta (#72)|CI0"
# "TCU-CB-EMBDD (#72)|(TCU|CB) EMBDD"
# "Alphanumeric-station-code (#100)|<pattern for digit-containing station IDs — likely not a remarks-text pattern at all, since this is a station-ID issue, not a remarks pattern>"
declare -a PATTERNS=(
    # #75 — bare ICG search, not anchored to a specific qualifier shape.
    # Review hits for the qualifier format that follows (PAST HR confirmed; others may surface new formats).
    "ICG-bare (#75 broadened) (bronze-uat-carryover)|\\bICG\\b"
    # #72a — CI0 standalone, not anchored to chained-cloud context.
    "CI0 (#72 broadened) (bronze-uat-carryover)|CI0( |\"|\$)"
    # #72b — EMBDD alone, not anchored to a preceding TCU/CB token.
    # Review what precedes each hit — may surface cloud types beyond TCU/CB worth adding to the pattern.
    "EMBDD-standalone (#72 broadened) (bronze-uat-carryover)|EMBDD"
    "VCSH (#60, closed)|VCSH"
    "Directional-arc-3pt (#69, closed)|[NSEW]{1,2}(-[NSEW]{1,2}){2,}"
    "AND-chain-direction (#69, closed)|[NSEW]{1,2} AND [NSEW]{1,2}"
    "Lightning-remark (#86, closed)|LTG"
    "Lightning-ALQDS (#86, closed)|LTG.*ALQDS"
    "Lightning-AT-AP (#86, closed)|LTG.*AT AP"
    "Predominant-cloud-type (#87, closed)|8/[0-9/]{3}"
    "Augmented-station-type (#88, closed)|A[O0][12]A"
    "Observation-program-status (#89, closed)|LAST (STFD )?OBS"
    "Alphanumeric-station-code (#100, closed)|(^| )K([0-9][A-Z0-9]{2}|[A-Z][0-9][A-Z0-9]|[A-Z]{2}[0-9]) [0-9]{6}Z"
     # #99 — broadened to catch ALQDS anywhere, not just zero-distance after a cloud type.
     # Will also catch lightning-remark ALQDS (already confirmed via #86) — filter those out manually,
     # keep anything where ALQDS follows a bare cloud-type token (TS/CB/TCU/ACC/CBMAM/VIRGA) rather than LTG.
     "ALQDS-anywhere (#99 broadened, closed)|ALQDS"
     # #105 — except-direction. Expect XCPT/XCP/EXCP/EXC followed by a compass point.
     "Except-direction (#105) (bronze-uat-carryover)| (XCPT|XCP|EXCP|EXC) (N|NE|E|SE|S|SW|W|NW)( |-|\"|\$)"
     # Out of scope but worth seeing if the 'expected' family shows up live.
     "Expected-family (not parsed, #105 scope note)| (EXPCD|EXPCTD|EXPTD|EXP) [NSEW]{1,2}( |\"|\$)"
     # #106 — space-separated continuation, 2+ points, bounded (the unbounded form gave false positives).
     "TS-continuation-space-separated (#106, closed)|(OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)( [NSEW]{1,2}){2,}( |\"|\$)"
     # #104 — ALQDS after a present-weather code.
     "ALQDS-after-weather (#104, closed)| (HZ|BR|FG|FU|DU|VCSH|VCTS|VCFG|VCRA|SH|TS)[A-Z]* ALQDS( |\"|\$)"
     # #104 — AND <qualifier> after a thunderstorm location.
     "TS-AND-qualifier (#104, closed)| (CB|TCU|TS|ACC|CBMAM|VIRGA) (OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)( [NSEW]{1,2})* AND (OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)( |\"|\$)"
     # #89 — VIA relay station on the observation-program remark.
     "Obs-program-VIA (#89, closed)|OBS/NEXT [0-9]{6}( ?Z| UTC|UTC)? VIA [A-Z]{4}"
     # Two directional-weather remarks in one report. Watch for a second one overwriting the first
     # (directionalWeather is single-valued). Not tied to an issue yet.
     "Two-directional-weather (single-valued field)|RMK.*(VCSH|VCTS|VCFG|VCRA|HZ|FG|BR) [NSEW]{1,2}.*(VCSH|VCTS|VCFG|VCRA|HZ|FG|BR) [NSEW]{1,2}"
     "116-recent-weather-main-body (closed)| (A|Q)[0-9]{4} RE[A-Z+-]+( |\"|\$)"
     "113-rvr-ft-trend-suffix (closed)|(^| )R[0-9]{2}[LRC]?/[MP]?[0-9]{4}(V[MP]?[0-9]{4})?FT/[UDN]( |\"|\$)"
     "121-runway-state-group (closed)|(^| )R[0-9]{2}[LRC]?/([0-9/][1259/]([0-8][0-9]|90|9[2-9]|//)|CLRD)(0[1-9]|[1-8][0-9]|90|9[1-5]|99|//)( |\"|\$)"
     "116-recent-weather (closed)|(^| )RE(//|[A-Z]{2,8})( |\"|\$)"
     "118-directional-weather-compass-follower (closed)|(^| )(VC[A-Z]{2}|HZ|FG|BR|FU|DU)( (N|NE|E|SE|S|SW|W|NW))+ ([NSEW][A-Z0-9]{2,}|NE|NW|SW)( |\"|\$)"
     "114-ts-location-space-separated-points (closed)|(^| )(TS|CB|TCU|ACC|CBMAM|VIRGA)( (OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS))? (N|NE|E|SE|S|SW|W|NW) (N|NE|E|SE|S|SW|W|NW)( |\"|\$)"
     "117-lightning-and-chain (closed)|(^| )LTG(IC|CC|CG|CA|CW)*( (OHD|VC|DSNT|AT AP))? [NSEW]{1,2}(-[NSEW]{1,2})* AND [NSEW]{1,2}(-[NSEW]{1,2})*( |\"|\$)"
     "115-vis-sector-or-second-location (closed)|(^| )VIS (([NSEW]{1,2}(-[NSEW]{1,2})*) [0-9]+(/[0-9]+)?( [0-9]+/[0-9]+)?|[0-9]+(/[0-9]+)?( [0-9]+/[0-9]+)? ([NSEW]{1,2}(-[NSEW]{1,2})*|RWY[0-9]{2}[LRC]?))( |\"|\$)"
     # #173 — main-body groups rejected since #138 (1.28.0) stay in unparsedMainBody and are
     # REJECTED parseIssues (#166); confirm both on live reports in UAT.
     "130-zero-denominator-visibility (bronze-uat-carryover)|(^|\"| )([0-9]+ )?[0-9]+/0SM( |\"|\$)"
     "138-vv-without-height (closed)|(^|\"| )VV///( |\"|\$)"
     # Pressure accepts 25.00-35.00 inHg and 850-1085 hPa; anything outside is rejected.
     # These also match a secondary altimeter in the remarks (#132).
     "138-altimeter-out-of-range (closed)|(^|\"| )A(0[0-9]{3}|1[0-9]{3}|2[0-4][0-9]{2}|350[1-9]|35[1-9][0-9]|3[6-9][0-9]{2}|[4-9][0-9]{3})( |\"|\$)"
     "138-qnh-out-of-range (closed)|(^|\"| )Q(0[0-7][0-9]{2}|08[0-4][0-9]|108[6-9]|109[0-9]|1[1-9][0-9]{2}|[2-9][0-9]{3})( |\"|\$)"
     # #132 — remark values that cannot be parsed are REJECTED parseIssues and stay in freeText.
     "132-remark-variable-visibility-zero-denominator (closed)|(^|\"| )VIS ([NSEW]{1,2} )?(([0-9]+ )?[0-9]+/0V|([0-9]+ )?[0-9]+(/[0-9]+)?V([0-9]+ )?[0-9]+/0( |\"|\$))"
     "132-remark-twr-sfc-visibility-zero-denominator (closed)|(^|\"| )(TWR|SFC) VIS ([0-9]+ )?[0-9]+/0( |\"|\$)"
     "132-remark-hail-size-invalid (closed)|(^|\"| )GR (0|0/[0-9]+|([0-9]+ )?[0-9]+/0)( |\"|\$)"
     # #140 — cloud types SkyCondition used to reject, on a main-body sky group or a remark okta.
     "140-cloud-type-vocabulary (closed)|(^|\"| )((FEW|SCT|BKN|OVC)[0-9]{3}(CF|SF|ACC|ACSL)|(CF|SF|ACC|ACSL)[0-9])( |\"|\$)"
     # #92 — bare cloud-type code (no okta) in the remarks.
     "92-bare-cloud-type (closed)|RMK.* (SC|AC|AS|CI|CU|ST|NS|CC|CS|SF|CF)( |\"|\$)"
     # #179 — directional weather with a hyphenated direction range (VCSH S-SW). The range must be
     # stored as one direction segment, with nothing left in freeText; also covers a location qualifier (SH DSNT S-SW).
     "179-directional-weather-direction-range (closed)|(^|\"| )(VC[A-Z]{2,4}|HZ|FG|BR|FU|DU|SH[A-Z]{0,4})( (OHD|VC|DSNT|DSIPTD|TOP|TR))?( [NSEW]{1,2}(-[NSEW]{1,2})*)* [NSEW]{1,2}(-[NSEW]{1,2})+( |\"|\$)"
     # #180 — temperature/dewpoint with a one- or three-digit value; rejected and kept in unparsedMainBody.
     "180-temp-dewpoint-truncated-dewpoint (closed)|(^|\"| )M?[0-9]{2}/M?([0-9]|[0-9]{3})( |\"|\$)"
     "180-temp-dewpoint-bad-temperature (closed)|(^|\"| )M?([0-9]|[0-9]{3})/M?[0-9]{2}( (A|Q)[0-9]{4}|\"|\$)"
     "211 malformed wind (4-digit) (closed)|\b[0-9]{4}(KT|MPS)\b"
     "211/207 bare M sky condition (closed)|SM M [M0-9]{2}/"
     "211 cloud cover glued to text (closed)|\b(FEW|SCT|BKN|OVC)[A-Z]+[0-9]{3}\b"
     "211 visibility and weather run together (closed)|\b[0-9]{4}[-+]?(RA|SN|DZ|TS|SH|FG|BR)"
     # #198 — pressure tendency group with one or both elements missing (5////, 5a///, 5/ccc).
     "198-pressure-tendency-missing-elements (closed)|(^|\"| )5([0-8/]///|/[0-9]{3})( |\"|\$)"
     # #198 exploratory — solidi mixed with digits inside the change (not parsed, stays in freeText).
     "198-pressure-tendency-mixed-change (exploratory) (closed)|(^|\"| )5[0-8/]([0-9][0-9]/|[0-9]/[0-9]|[0-9]//|/[0-9][0-9]|/[0-9]/|//[0-9])( |\"|\$)"
     # #218 — pressure tendency codes 3 and 8 (descriptions corrected to WMO code 0200 wording).
     "218-pressure-tendency-code-3-or-8 (closed)|RMK.* 5[38][0-9]{3}( |\"|\$)"
     # #129 — remark weather code joined to one compass point with a hyphen (VCSH-NE, -RA-SW).
     # Must parse as directionalWeather with nothing left in freeText. Direction ranges (NE-SE) are excluded.
     "129-directional-weather-hyphen (closed)|(^|\"| )(VC(SH|TS|FG|PO|SS|DS|BLSN|BLDU|BLSA)|[-+]?(SH|TS)?(RA|SN|DZ|GR|GS|PL|BR|FG|HZ|FU|DU|SA)+|SH)-(N|NE|E|SE|S|SW|W|NW)( |\"|\$)"
     # #129 — remark weather code followed by a location qualifier (SH DSNT N, SHRA OHD).
     # Thunderstorm/cloud locations (CB DSNT, TS DSNT) are a separate grammar and are excluded.
     "129-remark-weather-location-qualifier (closed)|RMK.* (VC(SH|TS)|[-+]?(SH|TS)?(RA|SN|DZ|GR|GS|PL|BR|FG|HZ|FU|DU|SA)+|SH) (DSNT|OHD|DSIPTD|TOP|TR)( |\"|\$)"
     # #232 — observation program status variants not covered by #89: LST, NXT, or day and time
     # separated by a space or slash. The #89 NEXT forms (OBS/NEXT 191300Z) do not match.
     "232-obs-program-status-variants (moved to METAR Bronze Parser Enhancements)|(^| )(LST (STFD )?OBS|LAST (STFD )?OBS( ?/ ?| )(NXT|NEXT [0-9]{2}[ /][0-9]{4}))"
     # #133 (exception-handling policy) and #146 (no-station NPE) have no raw-report pattern:
     # they are confirmed from the UAT logs (no parser WARN/ERROR, no "disabled for the rest of
     # this section", no "Unexpected error parsing METAR data").
     # #193 Parse QFE / QNH remark groups (mmHg with optional hPa)
     "193-qfe (closed)|QFE[0-9]{3}(/[0-9]{3,4})?( |$)"
     "193-qnh-mmhg (closed)|QNH[0-9]{3}( |$)"
     "193-qfe-qnh-variant (closed)|Q(FE|NH) [0-9]|QFE[0-9]{3}/[0-9]{1,2}( |$)"
     # #225 significant cloud type with a direction (ACSL NE) not recognized
     "225-significant-cloud (closed)|(^| )(ACSL|SCSL|CCSL|CBMAM|ACC)( |$)"
     "225-cloud-direction (closed)|(^| )(AC|AS|CC|CF|CI|CS|CU|NS|SC|SF|ST)[0-8]? (N|NE|E|SE|S|SW|W|NW)([- ]|$)"
     # Monitoring items not a fix awaiting UAT
     # #226 Weather begin/end group with a missing time (MM)
     "226-monitor-missing-event-time (Reviewed / No Action)|[A-Z]{2}[BE]MM"
     # #221 Temperature/dewpoint group rejected when dewpoint exceeds temperature; temperature lost
     "221-dewpoint-above-temp (bronze-uat-carryover)|(^| )([0-9])(0/\2[1-9]|1/\2[2-9]|2/\2[3-9]|3/\2[4-9]|4/\2[5-9]|5/\2[6-9]|6/\2[7-9]|7/\2[89]|8/\29)( |$)"
     "221-dewpoint-above-temp-neg (bronze-uat-carryover)|(^| )M([0-9])(1/M\20|2/M\2[01]|3/M\2[0-2]|4/M\2[0-3]|5/M\2[0-4]|6/M\2[0-5]|7/M\2[0-6]|8/M\2[0-7]|9/M\2[0-8])( |$)"
     "221-dewpoint-above-temp-sign (bronze-uat-carryover)|(^| )M[0-9]{2}/[0-9]{2}( |$)"
     # #223 — malformed cloud group (coverage, letters, height). Must not create a sky layer;
     # the whole token stays in unparsedMainBody (fixed by 9d0f5cf, deployed 2026-11-25).
     "223-malformed-cloud-group (closed)|(^| )(FEW|SCT|BKN|OVC)[A-Z]+[0-9]{3}( |\"|\$)"
     # #241 — minimum visibility group after a metric prevailing visibility (0350 0250SW).
     # Prevailing visibility must be the first group; minimum and direction in minimumVisibility.
     "241-minimum-visibility (closed)|(^| )[MP]?[0-9]{4}(NDV)? [0-9]{4}(N|NE|E|SE|S|SW|W|NW)?( |\"|\$)"
     # #241 — malformed three-digit minimum visibility (ENGM 300SW); stays in unparsedMainBody.
     "241-minimum-visibility-three-digit (Reviewed / No Action)|(^| )[0-9]{4} [0-9]{3}(N|NE|E|SE|S|SW|W|NW)( |\"|\$)"
     # #242 RVR values without the FT suffix are treated as feet
     "242-rvr-metres (closed)|(^| )R[0-9]{2}[LRC]?/[MP]?[0-9]{4}(V[MP]?[0-9]{4})?[NDU]?( |$)"
     # #191 Long METAR Bronze UAT round, November–December 2026 (uat-long-2026-11)
     "229-lone-intensity (bronze-uat-carryover)|RMK .*( |^)[-+]( |$)"
     # #236 Accept wind group with duplicated unit suffix (KTKT), recording a correction parse issue
     "236-wind-dup-unit (bronze-uat-carryover)|(^| )(VRB|[0-9]{3})[0-9]{2,3}(G[0-9]{2,3})?(KTKT|MPSMPS|KMHKMH)( |$)"
     # #249 The variable wind direction group (dndndnVdxdxdx) is consumed but not stored
     "249-wind-variability (closed)|(^| )(VRB|[0-9]{3})[0-9]{2,3}(G[0-9]{2,3})?(KT|MPS|KMH) [0-9]{3}V[0-9]{3}( |$)"
     # #251 Russian cloud base remark QBBhhh (cloud base in metres) not recognized
     "251-qbb-cloud-base (closed)|RMK.* QBB[0-9]{3}( |$)"
     # #257 — minus-zero temperature/dewpoint (M00, or sign 1 with 000 in remark groups).
     # Must be stored as 0.0, never -0.0. Main body: M00 as temperature or dewpoint.
     "257-minus-zero-main-body (confirmed; remarks carried over)|(^| )(M00/M?[0-9]{2}|M?[0-9]{2}/M00)( |\"|\$)"
     # Remarks: hourly T-group with 1000, 6-hour max/min 11000/21000, 24-hour group with 1000.
     "257-minus-zero-remarks (bronze-uat-carryover)|(^| )(T(1000[01][0-9]{3}|[01][0-9]{3}1000|1000)|[12]1000|4(1000[01][0-9]{3}|[01][0-9]{3}1000))( |\"|\$)"
     # #223 Bare sky coverage code without a height (FEW from remark text under misspelled marker RMRKS)
     "223-vv-unmeasurable (closed)|(^| )VV///( |$)"
     # #262 The parse-failure fallback loses rawText and sets observationTime to the fetch time
     "262-time-wind-no-space (bronze-uat-carryover)|(^| )[0-9]{6}Z[0-9]{5}(G[0-9]{2,3})?(KT|MPS|KMH)( |$)"
     #  #59 Jamaica — ceilometer cloud-detection remark
     "59-ceilometer-remark (closed)|RMK.* CLD FROM CEILOMETER RWY [0-9]{2}[LCR]?( |$)"
     # #260 likelyIMC/likelyVMC ignore visibility reported in metres
     "260-imc-metre-visibility (closed)|(KT|MPS|KMH)( [0-9]{3}V[0-9]{3})? [0-4][0-9]{3}( |$)"
     # #194 Parse sea state group W../H.. in main body (EHJR)
     "194-sea-state (closed)|(^| )W(M?[0-9]{2}|//)/(S[0-9/]|H([0-9]{1,3}|/{1,3}))( |$)"
     # #269 A bare number is stored as the altimeter setting and overwrites a pressure group parsed earlier in the report
     "269-bare-altimeter (bronze-uat-carryover)|(^| )(A|AA|Q|QNH) [0-9O]{3,4}( |$)"
     # #270 A single-match group handler matches again and replaces the value it stored
     "270-dual-altimeter (closed)|( |^)Q[0-9]{4} A[0-9]{4}( |$)"
     "270-second-wind (closed)|^([^TBR]|T[^E]|B[^E]|R[^M])* [0-9/]{3}[0-9]{2}(G[0-9]{2,3})?(KT|MPS) ([^TBR]|T[^E]|B[^E]|R[^M])* [0-9/]{3}[0-9]{2}(G[0-9]{2,3})?(KT|MPS)( |$)"
)

for entry in "${PATTERNS[@]}"; do
    label="${entry%%|*}"
    pattern="${entry#*|}"

    echo "=== ${label} ==="
    echo "Pattern: ${pattern}"

    matches="$(grep -E "${pattern}" "${BULK_FILE}" | awk -F'","' '{print $1}' | sed 's/^"//' 2>/dev/null)"

    if [[ -z "${matches}" ]]; then
        echo "(no matches in this snapshot)"
    else
        echo "${matches}" | sort -u | head -20
    fi

    echo ""
done

echo "Full snapshot retained at: ${BULK_FILE}"
echo "(Review matches above, pick stations to add to wethuat_metar_ingest.sh.)"
