/*
 * NoakWeather Engineering Pipeline(TM) is a multi-source weather data engineering platform
 * Copyright (C) 2025-2026 bclasky1539
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package weather.processing.parser.noaa;

import java.util.regex.Pattern;

/**
 * Class representing the regular expressions used for decoding Metar and
 * TAF data
 *
 * @author bclasky1539
 *
 */
public final class RegExprConst {

    // Private constructor to prevent instantiation
    private RegExprConst() {
        throw new UnsupportedOperationException("Utility class - do not instantiate");
    }

    // Weather string value for Remarks ('RMK')
    public static final String EXTENDED_REMARKS = "RMK";

    // One of the 8 compass points that DirectionSegment accepts, standing alone as a token
    private static final String COMPASS_POINT = "(?:NE|NW|SE|SW|N|E|S|W)(?![A-Z0-9])";
    private static final String COMPASS_SEGMENT = COMPASS_POINT + "(?:-" + COMPASS_POINT + ")*+";
    // A point or hyphenated range (S, S-SW, N-NE-E), ending at a token boundary
    private static final String DIRECTION_SEGMENT = COMPASS_POINT + "(?:-" + COMPASS_POINT + ")*+(?=\\s|$)";

    /**
     * Altimeter setting body shared by the main-body and remarks patterns: a unit
     * prefix (A, AA, Q, QNH) or the INS suffix, then 3-4 digits or ////.
     */
    private static final String ALTIMETER_BODY =
            "(?<unit>A{1,2}|Q|QNH)?(?<press>[\\dO]{3,4}|////)(?<unit2>INS)?(?=\\s|$)";

    /**
     * Requires a unit prefix or the INS suffix. Without it, a bare 3- or 4-digit
     * token would be read as an altimeter setting: a wind shift time ("2530") in
     * the remarks, or a number separated from its prefix ("A 2982") in the main
     * body, which would replace a pressure group parsed earlier (#269).
     */
    @SuppressWarnings("java:S5843") // Complex regex required for altimeter unit/OCR variations
    private static final String ALTIMETER_UNIT_REQUIRED =
            "(?=(?:A{1,2}|Q|QNH)[\\dO/]|[\\dO]{3,4}INS(?=\\s|$))";

    /**
     * Month, Day and Year (optional at start of METAR/TAF)
     * Example: "2024/11/02 16:51"
     */
    public static final Pattern MONTH_DAY_YEAR_PATTERN = Pattern.compile("^(?<year>\\d{4})/(?<month>\\d{2})/(?<day>\\d{2})\\s+(?<time>\\d{2}:\\d{2})?\\s+");

    /**
     * Station, Day, Time and Valid Time Period
     * Example: "KJFK 121851Z" or "EGLL 121820Z 1218/1318"
     * Complexity is required to capture all optional components of station/time format
     */
    @SuppressWarnings("java:S5843") // Complex regex required for METAR station/time format
    public static final Pattern STATION_DAY_TIME_VALTMPER_PATTERN = Pattern.compile("^(?<station>[A-Z][A-Z0-9]{3})\\s+(?<zday>\\d{2})(?<zhour>\\d{2})(?<zmin>\\d{2})Z\\s?((?<bvaltime>\\d{4})/(?<evaltime>\\d{4}))?\\s+");

    /**
     * Pattern for TAF station ID and issue time
     * Example: "KJFK 151800Z"
     */
    public static final Pattern STATION_AND_ISSUE_TIME_PATTERN = Pattern.compile("^(?<station>[A-Z]{4})\\s+" + "(?<zday>\\d{2})(?<zhour>\\d{2})(?<zmin>\\d{2})Z");

    /**
     * Pattern for TAF validity period
     * Example: "1518/1624"
     */
    public static final Pattern VALIDITY_PERIOD_PATTERN = Pattern.compile("^(?<from>\\d{4})/(?<to>\\d{4})");

    /**
     * Report type (METAR or SPECI)
     * Example: "METAR", "SPECI"
     */
    public static final Pattern REPORT_TYPE_PATTERN = Pattern.compile("^(METAR|SPECI)\\s+");

    /**
     * Report Modifier (AUTO, COR, AMD, etc.)
     * Example: "AUTO", "COR", "AMD"
     */
    public static final Pattern REPORT_MODIFIER_PATTERN = Pattern.compile("^(?<mod>AMD|AUTO|FINO|NIL|TEST|CORR?|RTD|CC[A-G])\\s+");

    /**
     * Wind, Wind Variability
     * Example: "28016KT", "VRB03KT", "18016G28KT 180V240"
     * A unit written twice ("KTKT", "MPSMPS", "KMHKMH") is captured in dupunits so the
     * group can be parsed with a correction recorded (#236). Any other repeat or
     * malformed unit ("KTT", "KTSKTS", "KTMPS") does not match.
     * Complexity is required to capture wind direction, speed, gusts, units, and variability
     */
    @SuppressWarnings("java:S5843") // Complex regex required for wind format with all variations
    public static final Pattern WIND_PATTERN = Pattern.compile("^(?<dir>\\d{3}|/{1,5}|MMM|VRB)(?<speed>\\d{2,3})?(?<inden>G(?<gust>\\d{2,3}))?(?<units>KTS?|LT|K|T|KMH|MPS)(?<dupunits>(?<=KT)KT|(?<=MPS)MPS|(?<=KMH)KMH)?\\s?((?<varfrom>\\d{3})V(?<varto>\\d{3}))?\\s+");

    /**
     * Visibility
     * Example: "10SM", "9999", "1 1/2SM", "CAVOK"
     * Complexity is required to handle statute miles, meters, CAVOK, fractions, and direction
     */
    @SuppressWarnings("java:S5843") // Complex regex required for multiple visibility formats
    public static final Pattern VISIBILITY_PATTERN = Pattern.compile("^(?<vis>(?<dist>[MP]?\\d{4}|////)(?<dir>[NSEW][EW]?|NDV)?|(?<distu>[MP]?(\\d+|\\d{1,2}/\\d{1,2}|\\d+\\s+\\d/\\d))(?<units>SM|KM|M|U)|NDV|CAVOK)\\s+");

    /**
     * METAR visibility: the {@link #VISIBILITY_PATTERN} body, plus the ICAO minimum
     * visibility group (VNVNVNVNDv) when it directly follows a four-digit metre
     * prevailing visibility, e.g. "0350 0250SW" or "4000 1500". The minimum is only
     * recognized in that position, so a later four-digit token cannot be read as the
     * minimum visibility.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for multiple visibility formats
    public static final Pattern METAR_VISIBILITY_PATTERN = Pattern.compile("^(?<vis>(?<dist>[MP]?\\d{4}|////)(?<dir>[NSEW][EW]?|NDV)?"
            + "(?:\\s+(?<mindist>\\d{4})(?<mindir>[NSEW][EW]?)?(?=\\s))?"
            + "|(?<distu>[MP]?(\\d+|\\d{1,2}/\\d{1,2}|\\d+\\s+\\d/\\d))(?<units>SM|KM|M|U)|NDV|CAVOK)\\s+");

    /**
     * Runway state group (runway surface condition): "R23R/1///60", "R05R/090060", "R34L/CLRD70", "R24///////"
     * Format Rdd/ERCReeBB: deposit, extent, depth, friction; or Rdd/CLRDBB when contamination has cleared.
     * Each field accepts only its defined codes, so an invalid group stays visible in unparsedMainBody.
     * MUST be registered before RUNWAY_PATTERN: both start with Rdd/.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for runway state code fields
    public static final Pattern RUNWAY_STATE_PATTERN = Pattern.compile("^R(?<name>\\d{2}[LRC]?)/(?:(?<clrd>CLRD)|(?<deposit>[0-9/])(?<extent>[1259/])(?<depth>[0-8]\\d|90|9[2-9]|//))" + "(?<friction>0[1-9]|[1-8]\\d|90|9[1-5]|99|//)(?=\\s|$)");

    /**
     * RVR Runway visual range
     * Example: "R28L/1200V1800FT", "R06/P6000FT", "R24/P1500N", "R08L/0800V1000FT/N"
     * The trend (U/D/N) appears either directly after a metre value (captured by "unit")
     * or after "FT" with a slash (captured by "trend").
     * Runway state groups (Rdd/ERCReeBB, Rdd/CLRDBB) are matched by RUNWAY_STATE_PATTERN, not here.
     * Complexity is required to capture runway designator, visibility range, units and trend
     */
    @SuppressWarnings("java:S5843") // Complex regex required for runway visual range format
    public static final Pattern RUNWAY_PATTERN = Pattern.compile("^(RVRNO|R(?<name>\\d{2}(?<inden>[RLC])?))/(?<low>[MP]?(?<lvalue>\\d{1,4}))(V(?<high>[MP]?\\d{4}))?(?<unit>FT|N|D|U)?(?:/(?<trend>[UDN]))?\\s+");

    /**
     * Present weather
     * Example: "-RA BR", "+TSRA", "VCFG"
     * A token made only of intensity or vicinity markers (a lone "-", "+" or "VC")
     * names no weather and does not match.
     * Complexity is required to capture intensity, descriptor, precipitation, obscuration, and other phenomena
     */
    @SuppressWarnings("java:S5843") // Complex regex required for weather phenomena combinations
    public static final Pattern PRESENT_WEATHER_PATTERN = Pattern.compile("^(?!(?:VC|-|\\+)*+\\s)(?<int>(?:VC|-|\\+)*+)(?<desc>(?:MI|PR|BC|DR|BL|SH|TS|FZ)++)?(?<prec>(?:DZ|RA|SN|SG|IC|PL|GR|GS|UP|/)*+)(?<obsc>BR|FG|FU|VA|DU|SA|HZ|PY)?(?<other>PO|SQ|FC|SS|DS|NSW|/++)?(?<int2>[-+])?\\s++");

    /**
     * Recent weather (RE groups): weather during the past hour that has ended or weakened.
     * Example: "REDZRA", "RESHRA", "RETSRA", "RE//" (not observable)
     * Same code grammar as present weather but without intensity or vicinity (not allowed for recent weather).
     */
    @SuppressWarnings("java:S5843") // Complex regex required for weather phenomena combinations
    public static final Pattern RECENT_WEATHER_PATTERN = Pattern.compile("^RE(?<code>//|(?=[A-Z]{2})(?:MI|PR|BC|DR|BL|SH|TS|FZ)?(?:DZ|RA|SN|SG|IC|PL|GR|GS|UP)*+" + "(?:BR|FG|FU|VA|DU|SA|HZ|PY)?(?:PO|SQ|FC|SS|DS)?)(?=\\s|$)");

    /**
     * Sky condition (cloud layers)
     * Layer codes (FEW, SCT, BKN, OVC, VV) require a height: digits, or /// when it
     * could not be measured (VV/// for an obscured sky). A bare layer code ("FEW",
     * "BKNCB") does not match and stays in unparsedMainBody. Whole-sky codes
     * (SKC, CLR, NSC, NCD) stand alone.
     * <p>
     * Example: "FEW250", "SCT100", "BKN050CB", "OVC020"
     */
    @SuppressWarnings("java:S5843") // Complex regex required for weather phenomena combinations
    public static final Pattern SKY_CONDITION_PATTERN = Pattern.compile("^(?<cover>CLR|SKC|SCK|NSC|NCD|///|(?:VV|BKN|SCT|FEW|[O0]VC)(?=[\\dO]{2,4}|///))(?<height>[\\dO]{2,4}|///)?(?<cloud>([A-Z][A-Z]+|///))?(?=\\s|$)");

    /**
     * Temperature and Dewpoint
     * Example: "22/12", "M05/M12", "15/", "//12"
     * M prefix indicates negative temperature
     * <p>
     * Digits are matched as \d+ on purpose: the handler requires exactly two and rejects
     * any other count (e.g. a truncated "04/0") as a REJECTED tempDewpoint issue, keeping
     * the group in unparsedMainBody.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for weather phenomena combinations
    public static final Pattern TEMP_DEWPOINT_PATTERN = Pattern.compile("^((?<signt>[-M])?(?<temp>\\d+)|//|XX|MM)/((?<signd>[-M])?(?<dewpt>\\d+)|//|XX|MM)?\\s+");

    /**
     * Altimeter setting (pressure)
     * US: "A3015" (30.15 inHg)
     * ICAO: "Q1013" (1013 hPa)
     * Also: "QNH1013"
     */
    public static final Pattern ALTIMETER_PATTERN = Pattern.compile("^" + ALTIMETER_UNIT_REQUIRED + ALTIMETER_BODY);

    /**
     * Sea surface temperature and state of the sea or significant wave height in the
     * METAR main body, reported by offshore stations (WMO FM 15 WTsTs/SS' or
     * WTsTs/HHsHsHs) (#194). The wave height is in decimetres. "//" marks a value
     * that is not reported.
     * <p>
     * Examples: W13/H9, W12/H40, WM01/S3, W///H//
     */
    public static final Pattern SEA_STATE_PATTERN = Pattern.compile(
            "^W(?<temp>M?\\d{2}|//)/(?:S(?<state>[0-9/])|H(?<height>\\d{1,3}|/{1,3}))(?=\\s|$)");

    /**
     * Secondary altimeter in remarks (e.g. "A2977", "Q1009", "QNH1009", "2977INS").
     * <p>
     * Same body as {@link #ALTIMETER_PATTERN}, but a unit is required: either a
     * prefix (A, AA, Q, QNH) or the INS suffix. Without it, any bare 4-digit
     * remark token (e.g. a wind shift time "2530") would be read as an
     * altimeter setting. The main-body pattern is unchanged.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for altimeter unit/OCR variations
    public static final Pattern SECONDARY_ALTIMETER_PATTERN = Pattern.compile("^" + ALTIMETER_UNIT_REQUIRED + ALTIMETER_BODY);

    /**
     * QFE (pressure at aerodrome elevation) in the remarks section, reported in
     * millimeters of mercury by Russian-region stations, optionally followed by
     * the hPa value.
     * <p>
     * Examples: QFE759, QFE752/1003, QFE640/853
     */
    public static final Pattern QFE_PATTERN = Pattern.compile("^QFE(?<mmhg>\\d{3})(?:/(?<hpa>\\d{3,4}))?(?=\\s|$)");

    /**
     * Lowest cloud base height (QBB) in the remarks section, reported in whole
     * metres by stations in the Russian region and CIS (#251).
     * <p>
     * Examples: QBB080, QBB150
     */
    public static final Pattern QBB_PATTERN = Pattern.compile("^QBB(?<metres>\\d{3})(?=\\s|$)");

    /**
     * Ceilometer cloud reading in the remarks section, used by MKJP (#59): the
     * ceilometer at a runway reports either one or more layers with heights in feet,
     * or NCD (no cloud detected).
     * <p>
     * Examples: CLD FROM CEILOMETER RWY 30 SCT 3400FT, CLD FROM CEILOMETER RWY 30 NCD
     */
    public static final Pattern CEILOMETER_PATTERN = Pattern.compile(
            "^CLD FROM CEILOMETER RWY (?<runway>\\d{2}[LCR]?)(?<layers>(?: (?:FEW|SCT|BKN|OVC) \\d{3,5}FT)+| NCD)(?=\\s|$)");

    /**
     * One layer inside a ceilometer cloud reading, e.g. "SCT 3400FT" (#59).
     */
    public static final Pattern CEILOMETER_LAYER_PATTERN = Pattern.compile(
            "(?<cover>FEW|SCT|BKN|OVC) (?<height>\\d{3,5})FT");

    /**
     * One or more space-separated direction segments following a present-weather
     * remark, e.g. "E SE", "N NE S SW", "S-SW", "S-SW W".
     * Each segment is a compass point or a hyphenated range and must end at a token
     * boundary. So a following token that starts with a compass letter (SLP186, STNRY,
     * WSHFT, NOSPECI) is never partly consumed, and a range is kept whole
     * rather than leaving "-SW" behind in free text.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for compass direction list
    public static final Pattern DIRECTION_LIST_PATTERN = Pattern.compile("^(" + DIRECTION_SEGMENT + "(?:\\s+" + DIRECTION_SEGMENT + ")*+)");

    /**
     * No Significant Change (NOSIG)
     * Ends on a token boundary, so NOSIG also matches as the last token of the main
     * body, e.g. after a skipped token.
     */
    public static final Pattern NO_SIG_CHANGE_PATTERN = Pattern.compile("^(?<nosigchng>NOSIG)(?=\\s|$)");

    /**
     * Funnel Cloud (Tornadic activity_B/E(hh)mm_LOC/DIR_(MOV)). At manual
     * stationS, tornadoes, funnel clouds, or waterspouts shall be coded in the
     * format, TORNADIC ACTIVITY_B/E(hh)mm_LOC/DIR_(MOV)
     * Complexity is required to capture type, begin/end time, location, and movement
     */
    public static final Pattern TRN_FC_WSP_PATTERN = Pattern.compile("^(?<type>TORNADO|FUNNEL CLOUD|WATERSPOUT) (?<betime>BE)(?<time>\\d+) (?<dirfrom>\\w) (?<verb>\\w+) (?<dirto>\\w)?\\s+");

    /**
     * Type of Automated Station (AO1, AO2, AO1A, or AO2A). AO1 or AO2 shall be
     * coded in all METAR/SPECI from automated stations; a trailing "A" suffix
     * (AO1A, AO2A) indicates the observation was manually augmented by a
     * human observer.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     */
    public static final Pattern AUTO_PATTERN = Pattern.compile("^A[O0](?<type>[12])(?<augmented>A)?(?=\\s|$)");

    /**
     * Beginning and End of Precipitation/Weather Phenomena.
     * <p>
     * Supports both minute-only and full timestamp formats:
     * - RAB05 → Rain began at :05 (2-digit format)
     * - FZRAB1159E1240 → Freezing rain began 11:59, ended 12:40 (4-digit format)
     * - RAB15E30 → Rain began :15, ended :30
     * - -RAB05 → Light rain began :05
     * - +TSRAB20E45 → Heavy thunderstorm with rain began :20, ended :45
     * <p>
     * - Begin time: (?<begint>\\d{2,4}) allows 2 OR 4 digits
     * - End time: (?<endt>\\d{2,4}) allows 2 OR 4 digits
     * - Added word boundary (?=\\s|$) to prevent over-matching
     * <p>
     * Time parsing logic (in handler):
     * - 2 digits (05) → minute only (:05)
     * - 4 digits (1159) → hour and minute (11:59)
     * <p>
     * Complexity is required to capture weather type and flexible begin/end time formats.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for precipitation timing format
    public static final Pattern BEGIN_END_WEATHER_PATTERN = Pattern.compile("^(?<int>(VC|-|\\+)*)(?<desc>(MI|PR|BC|DR|BL|SH|TS|FZ)+)?(?<prec>(DZ|RA|SN|SG|IC|PL|GR|GS|UP|/)*)(?<obsc>BR|FG|FU|VA|DU|SA|HZ|PY)?(?<other>PO|SQ|FC|SS|DS|NSW|/+)?(?<int2>[-+])?((?<begin>B)(?<begint>\\d{2,4}))?((?<end>E)(?<endt>\\d{2,4}))?(?=\\s|$|[A-Z])");

    /**
     * Sea-Level Pressure (SLPppp). At designated stations, the sea-level
     * pressure shall be coded in the format SLPppp
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "SLP210" = 1021.0 hPa
     */
    public static final Pattern SEALVL_PRESS_PATTERN = Pattern.compile("^(?<type>SLP)(?<press>\\d{3}|NO)(?=\\s|$)");

    /**
     * Peak Wind (PK_WND_dddff(f)/(hh)mm). The peak wind shall be coded in the
     * format, PK_WND_dddff(f)/(hh)mm of the next METAR
     * Complexity is required to capture direction, speed, and time.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "PK WND 28032/15"
     */
    public static final Pattern PEAK_WIND_PATTERN = Pattern.compile("^PK\\s+WND\\s+(?<dir>\\d{3})?(?<speed>P?\\d{2,3})/(?<hour>[01]\\d|2[0-3])?(?<min>[0-5]\\d)(?=\\s|$)");

    /**
     * Wind Shift (WSHFT_(hh)mm). A wind shift shall be coded in the format
     * WSHFT_(hh)mm
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "WSHFT 15 FROPA"
     */
    public static final Pattern WIND_SHIFT_PATTERN = Pattern.compile("^WSHFT (?<hour>[01]\\d|2[0-3])?(?<min>[0-5]\\d)(?:\\s+(?<front>FROPA))?(?=\\s|$)");

    /**
     * Wind at a specific location — altitude or runway (Norwegian/Arctic convention).
     * Reports wind speed/direction at a specific altitude or runway, distinct
     * from surface wind. Multiple entries can be chained in the same remarks
     * string (e.g. one runway reading followed by one altitude reading).
     * Example: "WIND 1400FT 23010KT", "WIND RWY 26 00000KT", "WIND RWY 32 VRB01KT"
     * Complexity mirrors WIND_PATTERN to support the same direction/speed/gust/unit variations
     */
    @SuppressWarnings("java:S5843") // Complex regex required for wind format with all variations
    public static final Pattern WIND_AT_LOCATION_PATTERN = Pattern.compile("^WIND\\s+(?:(?<height>\\d{3,5})FT|RWY\\s+(?<runway>\\d{1,2}[LRC]?))\\s+" + "(?<dir>\\d{3}|VRB)(?<speed>\\d{2,3})(G(?<gust>\\d{2,3}))?(?<unit>KTS?|MPS|KMH)(?=\\s|$)");

    /**
     * Tower or Surface Visibility (TWR_VIS_vvvvv or SFC_VIS_vvvvv). Tower
     * visibility or surface visibility shall be coded in the formats,
     * TWR_VIS_vvvvv or SFC_VIS_vvvvv, respectively.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "TWR VIS 1 1/2"
     */
    public static final Pattern TWR_SFC_VIS_PATTERN = Pattern.compile("^(?<type>TWR VIS|SFC VIS)\\s+(?<dist>\\d+\\s\\d/\\d|\\d{1,2}/\\d{1,2}|\\d{1,2})(?=\\s|$)");

    /**
     * Variable Prevailing Visibility (VIS [DIR] vnvnvnVvxvxvx).
     * <p>
     * Matches only the form the parser stores as {@code VariableVisibility}:
     * VIS, an optional single compass direction, a minimum distance, V, and a
     * maximum distance. Distances are a fraction (1/2), a mixed number (1 1/4)
     * or a whole number (2). Examples: "VIS 1/2V2", "VIS NE 2V4", "VIS 1 1/4V3".
     * <p>
     * Sector visibility (VIS [DIR] vvvvv, e.g. "VIS N-NE 2", "VIS 1/2 E-SE-SW-W")
     * and visibility at a second location (VIS vvvvv [LOC], e.g. "VIS 2 RWY11")
     * are not modeled and deliberately do not match, so they surface whole in
     * remarks freeText instead of being partially consumed.
     * Tower and surface visibility (TWR VIS, SFC VIS) have their own patterns.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for variable visibility distances
    public static final Pattern VPV_SV_VSL_PATTERN = Pattern.compile("^(?<vis>VIS)\\s+(?:(?<dir>NE|NW|SE|SW|N|E|S|W)\\s+)?" + "(?<dist1>\\d+\\s+\\d{1,2}/\\d{1,2}|\\d{1,2}/\\d{1,2}|\\d+)" + "\\s*V\\s*" + "(?<dist2>\\d+\\s+\\d{1,2}/\\d{1,2}|\\d{1,2}/\\d{1,2}|\\d+)(?=\\s|$)");

    /**
     * Lightning (Frequency_LTG(type)_[LOC]_[DIR [AND DIR]...]).
     * Example: "OCNL LTGICCG VC", "LTG DSNT S AND SW", "OCNL LTGIC DSNT SE AND S-SW"
     * <p>
     * Direction is either ALQDS (alqds group) or a chain of one or more segments
     * joined by AND (dirchain group); each segment is a point or hyphenated range.
     * Each segment carries a token-boundary lookahead so the chain cannot consume
     * the start of a following token.
     * Complexity is required to capture frequency, types, location and direction chain
     */
    @SuppressWarnings("java:S5843") // Complex regex required for lightning format
    public static final Pattern LIGHTNING_PATTERN = Pattern.compile("^(?:(?<freq>OCNL|FRQ|CONS|CONTUS)\\s+)?LTG(?<types>(?:IC|CC|CG|CA|CW)+)?" + "(?:\\s+(?<loc>OHD|VC|DSNT|AT\\s+AP))?" + "(?:\\s+(?:(?<alqds>ALQDS)" + "|(?<dirchain>[NSEW]{1,2}+(?:-[NSEW]{1,2}+)*+(?=\\s|$)" + "(?:\\s+AND\\s+[NSEW]{1,2}+(?:-[NSEW]{1,2}+)*+(?=\\s|$))*+)))?(?=\\s|$)");

    /**
     * Thunderstorm Location (TS_LOC_(MOV_DIR)) [Plain Language].
     * Thunderstorm(s) shall be coded in the format, TS_LOC_(MOV_DIR)
     * Significant Cloud Types - Cumulonimbus (CB), Towering Cumulus (TCU),
     * Altocumulus Castellanus (ACC) Cumulonimbus Mammatus (CBMAM), Virga (VIRGA)
     * Example: "TS SE MOV E", "CB OHD", "TCU DSNT S", "CB DSNT E SE MOV SW"
     * <p>
     * The direction chain is one or more segments separated by whitespace or
     * AND; each segment is a point or a hyphenated range (e.g. "E SE",
     * "N AND E-SE"). Each segment is followed by a token-boundary lookahead so
     * a continuation step can never consume the start of a following token
     * such as MOV, SLP142 or SNINCR (see #118).
     * Complexity is required to capture cloud type, location, and movement
     */
    @SuppressWarnings("java:S5843") // Complex regex required for cloud location format
    public static final Pattern TS_CLD_LOC_PATTERN = Pattern.compile("^(?<type>TS|CB|TCU|VIRGA)(?!\\d)(?!\\s+EMBDD(?=\\s|$))\\s*" + "(?<loc>OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)?\\s*" + "(?<dirchain>[NSEW]{1,2}+(?:-[NSEW]{1,2}+)*+(?=\\s|$)" + "(?:\\s+(?:AND\\s+)?[NSEW]{1,2}+(?:-[NSEW]{1,2}+)*+(?=\\s|$))*+)?" + "(?:\\s*MOV\\s*(?<dirm>[NSEW]{1,2}))?(?=\\s|$)");

    /**
     * Pattern for "except [direction]" remarks (XCPT, XCP, EXCP, EXC — all
     * meaning "except"), indicating a reported condition does not apply in
     * the given direction(s). Not to be confused with EXPCD/EXPCTD/EXPTD/EXP
     * ("expected"), which has a different meaning and is out of scope here.
     * <p>
     * Same direction-chain grammar as TS_CLD_LOC_PATTERN: supports a single
     * compass point, a hyphenated range/arc, or multiple AND-joined segments.
     * <p>
     * Examples:
     * - XCPT N → except to the north
     * - XCP N-NE → except north to northeast
     * - EXCP N AND SW → except to the north and to the southwest
     */
    @SuppressWarnings("java:S5843") // Complex regex required for cloud location format
    public static final Pattern EXCEPT_DIRECTION_PATTERN = Pattern.compile("^(?:XCPT|XCP|EXCP|EXC)\\s+(?<dirchain>[NSEW]{1,2}+(?:-[NSEW]{1,2}+)*+(?:\\s+AND\\s+[NSEW]{1,2}+(?:-[NSEW]{1,2}+)*+)*+)(?=\\s|$)");

    /**
     * Continuation form of a thunderstorm/cloud-location remark: the cloud type
     * is omitted because it is implied by the immediately preceding clause
     * (e.g. "TCU NW DSNT N NE S SW" - the DSNT clause continues the TCU).
     * <p>
     * Requires a location qualifier. Segments (a point or a hyphenated range)
     * are separated by whitespace or AND. Only attempted by the parser right
     * after a successful TS_CLD_LOC_PATTERN match in the same call.
     */
    @SuppressWarnings("java:S5843") // Complex regex required for continuation direction-chain format
    public static final Pattern TS_CLD_LOC_CONTINUATION_PATTERN = Pattern.compile("^(?<loc>OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)\\s+" + "(?<dirchain>" + COMPASS_SEGMENT + "(?:(?:\\s+AND)?\\s+" + COMPASS_SEGMENT + ")*+)" + "(?:\\s+MOV\\s+(?<dirm>" + COMPASS_POINT + "))?(?=\\s|$)");

    /**
     * "ALQDS" (all quadrants) standing alone as a token, following a present-weather remark.
     */
    public static final Pattern ALL_QUADRANTS_PATTERN = Pattern.compile("^ALQDS(?=\\s|$)");

    /**
     * Location qualifier after a weather code in remarks, e.g. "SH DSNT N", "SHRA OHD".
     * Same qualifiers as TS_CLD_LOC_PATTERN except ALQDS, which ALL_QUADRANTS_PATTERN matches.
     */
    public static final Pattern REMARK_WEATHER_LOCATION_PATTERN = Pattern.compile("^(?<loc>OHD|VC|DSNT|DSIPTD|TOP|TR)(?=\\s|$)");

    /**
     * A remark weather code joined to one compass point by a hyphen, e.g. "VCSH-NE"
     * (MBSC). Only a single point: a hyphenated range after a weather code is not modeled.
     */
    public static final Pattern WEATHER_HYPHEN_DIRECTION_PATTERN = Pattern.compile("^(?<wx>[-+]?(?:VC)?[A-Z]{2,})-(?<dir>NE|NW|SE|SW|N|E|S|W)(?=\\s|$)");

    /**
     * "AND <qualifier>" continuation: the same cloud type reported at an additional
     * location qualifier, with no direction (e.g. "CB OHD AND ALQDS"). Only attempted
     * after a successful TS_CLD_LOC_PATTERN match in the same handler call.
     */
    public static final Pattern TS_CLD_LOC_AND_QUALIFIER_PATTERN = Pattern.compile("^AND\\s+(?<loc>OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)(?=\\s|$)");

    /**
     * Pressure Rising or Falling Rapidly (PRESRR or PRESFR)
     */
    public static final Pattern PRES_RF_RAPDLY_PATTERN = Pattern.compile("^PRES(?<presrisfal>\\w)\\w(?=\\s|$)"

    );

    /**
     * Icing
     * Complexity is required to capture icing type and additional information
     */
    @SuppressWarnings("java:S5843") // Complex regex required for icing format
    public static final Pattern ICING_PATTERN = Pattern.compile("^(?<type>ICG)((?<typeic>IC)?(?<typeip>IP)?)\\s(?<extra>\\w{4}\\s\\w{2})(?=\\s|$)");

    /**
     * 6-hour maximum and minimum temperature in tenths degrees C format; 1sTTT
     * and 2sTTT
     * Example: "10142" or "20012"
     */
    public static final Pattern TEMP_6HR_MAX_MIN_PATTERN = Pattern.compile("^(?<type>[12])(?<sign>[01])(?<temp>\\d{3})(?=\\s|$)");

    /**
     * Hourly Precipitation Amount (Prrrr). At designated automated stations,
     * the hourly precipitation amount shall be coded in the format, Prrrr.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "P0015" = 0.15 inches
     */
    public static final Pattern PRECIP_1HR_PATTERN = Pattern.compile("^(?<type>P)(?<precip>\\d{4}|/{4})(?=\\s|$)");

    /**
     * "PP" precipitation-amount group, distinct from the standard single-P
     * hourly precipitation group (PRECIP_1HR_PATTERN). Format and semantics
     * are not fully confirmed. The value is captured raw (3 digits) rather
     * than converted, pending further research. Observed at SPJC (South America)
     * but it may not be exclusive to that region.
     * Example: "PP000"
     */
    public static final Pattern PP_GROUP_PATTERN = Pattern.compile("^PP(?<value>\\d{3})(?=\\s|$)");

    /**
     * Predominant Cloud Type (8/C_L C_M C_H). Reports the predominant low,
     * middle, and high cloud type per WMO Cloud Atlas coding instructions
     * (sections 2.8.3.1-2.8.3.3). Each position is a single digit 0-9, or
     * "/" if that layer cannot be observed due to an overcast layer below.
     * Example: "8/903", "8/87/", "8/6//"
     */
    public static final Pattern PREDOMINANT_CLOUD_TYPE_PATTERN = Pattern.compile("^8/(?<low>[0-9/])(?<middle>[0-9/])(?<high>[0-9/])(?=\\s|$)");

    /**
     * 3-hour pressure tendency
     * Examples: "52032", "54///", "5/123", "5////" (missing elements as solidi)
     */
    public static final Pattern PRESS_3HR_PATTERN = Pattern.compile("^(?<type>5)(?<tend>[0-8/])(?<press>\\d{3}|/{3})(?=\\s|$)");

    /**
     * 3- and 6-hour Precipitation (6RRRR). At designated stations, the 3- and
     * 6-hourly precipitation group shall be coded in the format 6RRRR 24-Hour
     * Precipitation Amount (7R24R24 R24R24). At designated stations, the
     * 24-hour precipitation amount shall be coded in the format, 7R24R24R24R24.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "60015" or "70123"
     */
    public static final Pattern PRECIP_3HR_24HR_PATTERN = Pattern.compile("^(?<type>[67])(?<precip>\\d{4}|/{4})(?=\\s|$)");

    /**
     * Hourly Temperature and Dew Point (TsnT'T'T'snT'dT'dT'd). At designated
     * stations, the hourly temperature and dew point group shall be coded to
     * the tenth of a degree Celsius in the format, TsnT'T'T'snT'dT'dT'd.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Example: "T02330139" = temp 23.3°C, dewpoint 13.9°C
     */
    public static final Pattern TEMP_1HR_PATTERN = Pattern.compile("^(?<type>T)(?<tsign>[01])(?<temp>\\d{3})(?:(?<dsign>[01])(?<dewpt>\\d{3}))?(?=\\s|$)");

    /**
     * 24-Hour Maximum and Minimum Temperature 4snTxTxTxsnTnTnTn; tenth of
     * degree Celsius; reported at midnight local standard time; 1 if
     * temperature below 0°C and 0 if temperature 0°C or higher, e.g.,
     * 400461006.
     * Example: "400461006"
     */
    public static final Pattern TEMP_24HR_PATTERN = Pattern.compile("^(?<type>4)(?<maxsign>[01])(?<maxtemp>\\d{3})(?<minsign>[01])(?<mintemp>\\d{3})(?=\\s|$)");

    /**
     * Density Altitude Example DENSITY ALT 800FT
     * Example: "DENSITY ALT 800FT"
     */
    public static final Pattern DENSITY_ALTITUDE_PATTERN = Pattern.compile("^(?<type>DENSITY ALT) (?<denalt>\\d{1,5})(?<units>FT)(?=\\s|$)");

    /**
     * Cloud type remark: [MDT] CLOUD[oktas] [location] [directions] [MOV/MOVG dir]
     * <p>
     * Sky Conditions FEW = 1 to 2 oktas; SCT (Scattered) = 3 to 4 oktas; BKN
     * (Broken) = 5 to 7 oktas; OVC (Overcast) = 8 oktas;
     * Examples AC8SC1, CI0, CI TR, MDT CU OHD-ALQDS, TCU EMBDD, CI MOVG NE,
     * ACSL NE, ACSL SW-S MOV E, ACC DSNT N AND W, CBMAM OHD MOV E.
     * <p>
     * Longer codes are listed before their prefixes (ACSL before AC, SCSL before SC,
     * CCSL before CC, CBMAM before CB), and the code must be followed by an okta
     * digit, whitespace or the end. This is necessary so SCSL is never read as SC plus "SL".
     * Directions use the same segment grammar as the thunderstorm location pattern.
     * Complexity is required to capture cloud type, coverage in oktas, location,
     * directions and movement
     */
    @SuppressWarnings("java:S5843") // Complex regex required for okta cloud format
    public static final Pattern CLOUD_OKTA_PATTERN = Pattern.compile("^(?<intensity>MDT\\s+)?" + "(?<cloud>TCU|ACSL|ACC|SCSL|CCSL|CBMAM|CB|CU|CF|ST|SC|SF(?!C\\s+VIS)|NS|AS|AC|CS|CC|CI)" + "(?=[0-8]|\\s|$)" + "(?<okta>[0-8](?=\\s|$|[A-Z]))?" + "(?:\\s+(?<location>OHD-ALQDS|ALQDS|OHD|TR|EMBDD|DSNT|DSIPTD|VC)(?=\\s|$))?" + "(?:\\s+(?<dirchain>" + DIRECTION_SEGMENT + "(?:\\s+(?:AND\\s+)?" + DIRECTION_SEGMENT + ")*+))?" + "(?:\\s+(?<verb>MOVG|MOV)\\s*(?<dirm>" + COMPASS_POINT + "))?");

    /**
     * Last Observation / Next Observation program status remark.
     * Indicates whether the station is staffed (STFD present) and when
     * the next observation will be issued.
     * Examples: LAST STFD OBS/NEXT 261200Z, LAST OBS/NEXT 101300UTC,
     * LAST STFD OBS / NEXT 271200 UTC
     */
    @SuppressWarnings("java:S5843") // Complex regex required for okta cloud format
    public static final Pattern LAST_OBS_PATTERN = Pattern.compile("^LAST\\s+(?<stfd>STFD\\s+)?OBS\\s*/\\s*NEXT\\s+(?<day>\\d{2})(?<hour>\\d{2})(?<minute>\\d{2})\\s?(?:Z|UTC)(?:\\s+VIA\\s+(?<via>[A-Z][A-Z0-9]{2,3}))?(?=\\s|$)");

    /**
     * Pressure (Q Codes) - QFE=Q-Field Elevation QNH=Q-Normal Height
     * QNE=Q-Normal Elevation QFE747/996, It is 744 mm of mercury = 996
     * millibars
     * Example: "QFE747/996", "QNH1013"
     */
    public static final Pattern PRESS_Q_PATTERN = Pattern.compile("^(?<pressq>QFE|QNH|QNE)(?:(?<pressmm>\\d{3,4})(?:/(?<pressmb>\\d{3,4}))?)?\\s+");

    /**
     * Automated Maintenance Data RVRNO: RVR missing; PWINO: precipitation
     * identifier information not available; PNO: precipitation amount not
     * available; FZRANO: freezing rain information not available; TSNO:
     * thunderstorm information not available (may indicate augmenting weather
     * observer not logged on); VISNO [LOC]: visibility at second location not
     * available, e.g. VISNO RWY06; CHINO [LOC]: (cloud-height- indicator) sky
     * condition at secondary location not available, e.g., CHINO RWY06. $:
     * Maintenance check indicator ASOS requires maintenance
     * Example: "RVRNO", "TSNO", "VISNO RWY06", "$"
     * Complexity is required to capture maintenance indicator type and optional location
     */
    @SuppressWarnings("java:S5843") // Complex regex required for maintenance data format
    public static final Pattern AUTOMATED_MAINTENANCE_PATTERN = Pattern.compile("^(?:(?<typeam>RVRNO|PWINO|PNO|FZRANO|TSNO|VISNO|CHINO)(?:\\s+(?<loc>RW?Y?\\d{1,2}[LCR]?|[NSEW]{1,2}))?|(?<typemc>\\$))(?:\\b|(?=\\s)|$)");

    /**
     * TAF TEMPO change group with validity period
     * Example: "TEMPO 3003/3011 -SHSN BKN040"
     * Captures the validity period (from/to times) for TEMPO groups
     */
    public static final Pattern TEMPO_PATTERN = Pattern.compile("^TEMPO\\s+(?<from>\\d{4})/(?<to>\\d{4})\\s+");

    /**
     * TAF BECMG change group with validity period
     * Example: "BECMG 3003/3011 18016KT"
     * Captures the validity period (from/to times) for BECMG groups
     */
    public static final Pattern BECMG_PATTERN = Pattern.compile("^BECMG\\s+(?<from>\\d{4})/(?<to>\\d{4})\\s+");

    /**
     * TAF PROB change group with validity period and optional TEMPO
     * Examples: "PROB30 3003/3011 SHRA", "PROB40 TEMPO 3003/3011 TSRA"
     * Captures probability percentage and validity period
     */
    // ^PROB(?<prob>\\d{2})(?:\\s+TEMPO)?\\s+(?<from>\\d{4})/(?<to>\\d{4})\\s+")
    public static final Pattern PROB_PATTERN = Pattern.compile("^PROB(?<prob>\\d{2})(?:\\s+TEMPO)?\\s+(?<from>\\d{4})/(?<to>\\d{4})\\s+");

    /**
     * TAF FM (From) change group with exact time
     * Example: "FM152100 21005KT P6SM SCT250"
     * Captures the exact date-time when permanent change occurs (DDHHMM format)
     */
    public static final Pattern FM_PATTERN = Pattern.compile("^FM(?<time>\\d{6})\\s+");

    /**
     * Start of a METAR trend (TEMPO, BECMG, ...); the main body stops there.
     * Not the TAF change groups ({@link #TEMPO_PATTERN} etc.): a METAR trend has no validity period.
     */
    public static final Pattern METAR_TREND_START_PATTERN = Pattern.compile("^\\s*+(?:TEMPO|BECMG|PROB\\d{2}|FM\\d{4})(?=\\s|$)");

    /**
     * TAF temperature forecast (TX/TN)
     * Examples: "TX15/1518Z", "TNM05/1510Z"
     * Captures type (X=max, N=min), optional sign (M=minus), temperature, day, hour
     */
    public static final Pattern TEMP_FORECAST_PATTERN = Pattern.compile("^T(?<type>[XN])(?<sign>M)?(?<temp>\\d{2})/(?<day>\\d{2})(?<hour>\\d{2})Z\\s*");

    /**
     * TAF validity period
     * Example: "1520/1624" means valid from 15th at 2000Z to 16th at 2400Z
     * Captures from/to times in DDHH format
     */
    public static final Pattern VALIDITY_PATTERN = Pattern.compile("^(?<from>\\d{4})/(?<to>\\d{4})\\s+");

    /**
     * Next Forecast By
     * Example: "NXT FCST BY 121600Z"
     */
    public static final Pattern NXT_FCST_BY_PATTERN = Pattern.compile("^(?<type>NXT FCST BY) (?<zday>\\d{2})(?<zhour>\\d{2})(?<zmin>\\d{2})Z\\s+");

    /**
     * Snow on Ground
     * Example: "SOG 5"
     */
    public static final Pattern SNOW_ON_GRND_PATTERN = Pattern.compile("^(?<type>SOG) (?<amt>\\d{1,3})\\s+");

    /**
     * Hail size (GR followed by size in inches).
     * Format: GR 1/2, GR 3/4, GR 1, GR 1 3/4
     * <p>
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Examples:
     * - "GR 1/2" → 0.5 inch hail
     * - "GR 1 3/4" → 1.75 inch hail
     * - "GR 2" → 2 inch hail
     */
    public static final Pattern HAIL_SIZE_PATTERN = Pattern.compile("^GR\\s+(?<size>\\d+\\s+\\d/\\d|\\d+/\\d+|\\d+)(?=\\s|$)");

    /**
     * Variable Ceiling (CIG minVmax).
     * Ceiling varies between minimum and maximum heights in hundreds of feet.
     * <p>
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Examples:
     * - "CIG 005V010" → Ceiling 500-1000 feet
     * - "CIG 020V035" → Ceiling 2000-3500 feet
     * - "CIG 010V015" → Ceiling 1000-1500 feet
     */
    public static final Pattern VARIABLE_CEILING_PATTERN = Pattern.compile("^CIG\\s+(?<min>\\d{3})V(?<max>\\d{3})(?=\\s|$)");

    /**
     * Ceiling Height at Second Site (CIG height [LOC]).
     * Ceiling at a specific location (usually runway).
     * Height is in hundreds of feet, location is optional.
     * <p>
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * Examples:
     * - "CIG 002 RY11" → Ceiling 200 ft at runway 11
     * - "CIG 005 RWY06" → Ceiling 500 ft at runway 06
     * - "CIG 010" → Ceiling 1000 ft (no location)
     * <p>
     * NOTE: This pattern must be checked AFTER VARIABLE_CEILING_PATTERN
     * to avoid conflicts (variable ceiling has "V" separator).
     */
    @SuppressWarnings("java:S5843") // Complex regex required for TAF group format
    public static final Pattern CEILING_SECOND_SITE_PATTERN = Pattern.compile("^CIG\\s+(?<height>\\d{3})(?:\\s+(?<loc>RY\\d{1,2}[LRC]?|RWY\\d{1,2}[LRC]?|TWR|APCH))?(?=\\s|$)");

    /**
     * Obscuration Layer ([Coverage] [Phenomenon] [Height]).
     * Represents obscuration like fog, mist, smoke at a specific height.
     * The value is required and the match ends at a token boundary, so a malformed
     * group does not match and surfaces whole in remarks freeText.
     * <p>
     * Examples:
     * - "FEW FG 000" → Few fog at ground level
     * - "SCT FU 010" → Scattered smoke at 1000 feet
     * - "BKN BR 005" → Broken mist at 500 feet
     * <p>
     * Coverage: FEW, SCT, BKN, OVC
     * Phenomenon: FG, BR, FU, HZ, DU, SA, VA, PY
     * Height: 3 digits (hundreds of feet)
     * <p>
     * NOTE: Spaces distinguish this from SKY_CONDITION_PATTERN which has no spaces.
     */
    public static final Pattern OBSCURATION_PATTERN = Pattern.compile("^(?<coverage>FEW|SCT|BKN|OVC)\\s+(?<phenomenon>FG|BR|FU|HZ|DU|SA|VA|PY)\\s+(?<height>\\d{3})(?=\\s|$)");

    /**
     * Unparsed token (catch-all)
     */
    public static final Pattern UNPARSED_PATTERN = Pattern.compile("^(?<unparsed>\\S+)\\s+");

    /**
     * Pattern for TAF report with optional date prefix
     * Example: "2025/12/15 20:57 TAF AMD KCLT ..."
     */
    public static final Pattern TAF_WITH_DATE_PREFIX = Pattern.compile("^\\d{4}/\\d{2}/\\d{2}\\s+\\d{2}:\\d{2}\\s+TAF\\b");

    /**
     * Pattern for TAF report starting with TAF keyword
     * Example: "TAF KJFK 151800Z ..."
     */
    public static final Pattern TAF_KEYWORD_START = Pattern.compile("^\\s*TAF\\s+");

    /**
     * Pattern for splitting TAF main body and remarks section
     * Matches RMK with at least one space on each side
     */
    public static final Pattern REMARKS_SEPARATOR = Pattern.compile("^\\s+RMK(?=\\s)",  // RMK followed by space (using lookahead)
            Pattern.CASE_INSENSITIVE);
}
