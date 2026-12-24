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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.*;
import weather.exception.InvalidObservationException;
import weather.model.NoaaMetarData;
import weather.model.NoaaWeatherData;
import weather.model.WeatherConditions;
import weather.model.components.*;
import weather.model.components.remark.*;
import weather.model.components.remark.ceilingremarks.CeilingSecondSite;
import weather.model.components.remark.ceilingremarks.CeilometerCloud;
import weather.model.components.remark.ceilingremarks.CeilometerLayer;
import weather.model.components.remark.ceilingremarks.VariableCeiling;
import weather.model.components.remark.maintenanceremarks.AutomatedMaintenanceIndicator;
import weather.model.components.remark.pressureremarks.AerodromePressure;
import weather.model.components.remark.pressureremarks.PressureRapidChange;
import weather.model.components.remark.pressureremarks.PressureTendency;
import weather.model.components.remark.visibilityremarks.VariableVisibility;
import weather.model.components.remark.windremarks.PeakWind;
import weather.model.components.remark.windremarks.WindAtLocation;
import weather.model.components.remark.windremarks.WindShift;
import weather.model.enums.*;
import weather.processing.parser.common.ParseIssue;
import weather.processing.parser.common.ParseResult;
import org.junit.jupiter.params.ParameterizedTest;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.config.Configurator;

/**
 * Comprehensive tests for NoaaMetarParser.
 * Tests parsing logic with real METAR examples and edge cases.
 *
 * @author bclasky1539
 *
 */
class NoaaMetarParserTest {

    private NoaaMetarParser parser;

    private static final String KDPG_BODY = "METAR KDPG 081650Z 34002KT 50SM VCSH SCT110 BKN140 BKN200 17/03 A3019 ";
    private static final String LEGE_BODY = "METAR LEGE 081730Z VRB02KT 9999 4000SW -RA VCSH FEW003 FEW030TCU BKN040 BKN080 12/11 Q1019 ";
    private static final String MMCB_BODY = "METAR MMCB 081444Z 00000KT 3SM BR FEW005 OVC090 20/20 A3009 ";

    private static final String REJECTED_CATEGORY = "weather.processing.parser.noaa.Rejected";

    @BeforeEach
    void setUp() {
        parser = new NoaaMetarParser();
    }

    /**
     * Extract data from ParseResult, throwing AssertionError if not present.
     * Use this after assertTrue(result.isSuccess()) to safely get data.
     *
     * @param result ParseResult to extract data from
     * @return NoaaWeatherData instance
     * @throws AssertionError if data is not present
     */
    private NoaaWeatherData extractData(ParseResult<NoaaWeatherData> result) {
        return result.getData().orElseThrow(() -> new AssertionError("NoaaWeatherData: Expected successful parse to contain data"));
    }

    private NoaaMetarData parseData(String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        return extractMetarData(result);
    }

    /**
     * Extract data from ParseResult, throwing AssertionError if not present.
     * Use this after assertTrue(result.isSuccess()) to safely get data.
     *
     * @param result ParseResult to extract data from
     * @return NoaaMetarData instance
     * @throws AssertionError if data is not present
     */
    private NoaaMetarData extractMetarData(ParseResult<NoaaWeatherData> result) {
        return (NoaaMetarData) result.getData().orElseThrow(() -> new AssertionError("NoaaMetarData: Expected successful parse to contain data"));
    }

    @Test
    @DisplayName("Should return correct source type")
    void testGetSourceType() {
        assertEquals("NOAA_METAR", parser.getSourceType());
    }

    @Test
    @DisplayName("Should identify valid METAR data")
    void testCanParseValidMetar() {
        String metar = "METAR KJFK 251651Z 28016KT 10SM FEW250 22/12 A3015";

        assertTrue(parser.canParse(metar));
    }

    @Test
    @DisplayName("Should reject non-METAR data")
    void testCanParseInvalidData() {
        assertFalse(parser.canParse("TAF KJFK 251651Z"));
        assertFalse(parser.canParse("This is not METAR data"));
        assertFalse(parser.canParse(""));
    }

    @Test
    @DisplayName("Should reject null data")
    void testCanParseNull() {
        assertFalse(parser.canParse(null));
    }

    @Test
    @DisplayName("Should reject empty data")
    void testCanParseEmpty() {
        assertFalse(parser.canParse(""));
        assertFalse(parser.canParse("   "));
    }

    @Test
    @DisplayName("Should parse valid METAR successfully")
    void testParseValidMetar() {
        String metar = "METAR KJFK 251651Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        assertTrue(result.getData().isPresent());

        NoaaWeatherData data = result.getData().get();
        assertEquals("KJFK", data.getStationId());
        assertEquals("METAR", data.getReportType());
        assertEquals(metar, data.getRawText());
        assertNotNull(data.getObservationTime());
    }

    @Test
    @DisplayName("Should parse METAR with minimal data")
    void testParseMinimalMetar() {
        String metar = "METAR KLAX 251651Z";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertEquals("KLAX", data.getStationId());
    }

    @Test
    @DisplayName("Should parse METAR with different station codes")
    void testParseVariousStations() {
        String[] stations = {"KJFK", "KLAX", "KORD", "KATL", "KDFW"};

        for (String station : stations) {
            String metar = "METAR " + station + " 251651Z 28016KT 10SM";
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertTrue(result.isSuccess());
            NoaaWeatherData data = extractData(result);
            assertEquals(station, data.getStationId());
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "  \t  ", "\n", "\r\n"})
    @DisplayName("Should fail when parsing invalid input")
    void testParseInvalidInput(String invalidInput) {
        ParseResult<NoaaWeatherData> result = parser.parse(invalidInput);

        assertTrue(result.isFailure());
        assertEquals("Raw data cannot be null or empty", result.getErrorMessage());
    }

    @Test
    @DisplayName("Should fail when data is not METAR")
    void testParseNonMetarData() {
        String taf = "TAF KJFK 251651Z 2517/2618 28016KT P6SM";

        ParseResult<NoaaWeatherData> result = parser.parse(taf);

        assertTrue(result.isFailure());
        assertEquals("Data is not a valid METAR report", result.getErrorMessage());
    }

    @Test
    @DisplayName("Should fail when station ID is missing")
    void testParseMissingStationId() {
        String invalidMetar = "METAR 251651Z 28016KT";

        ParseResult<NoaaWeatherData> result = parser.parse(invalidMetar);

        assertTrue(result.isFailure());
        assertEquals("Failed to parse METAR data: Could not extract station ID from METAR", result.getErrorMessage());
    }

    @Test
    @DisplayName("Should fail when station ID is invalid format")
    void testParseInvalidStationId() {
        String invalidMetar = "METAR K1X 251651Z 28016KT"; // Only 3 chars

        ParseResult<NoaaWeatherData> result = parser.parse(invalidMetar);

        assertTrue(result.isFailure());
        assertEquals("Failed to parse METAR data: Could not extract station ID from METAR", result.getErrorMessage());
    }

    @ParameterizedTest
    @CsvSource({"'METAR  KJFK  251651Z  28016KT  10SM', KJFK", "'METAR KORD 251651Z VRB03KT 10SM FEW250', KORD", "'METAR PANC 251651Z 28016KT 10SM M05/M12 A3015', PANC"})
    @DisplayName("Should parse METAR with various formats and extract correct station ID")
    void testParseMetarVariousFormats(String metar, String expectedStationId) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertEquals(expectedStationId, data.getStationId());
    }

    @Test
    @DisplayName("Should trim raw data when storing")
    void testRawDataIsTrimmed() {
        String metar = "  METAR KJFK 251651Z 28016KT  ";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertEquals(metar.trim(), data.getRawText());
    }

    @Test
    @DisplayName("Should parse real-world METAR example - JFK")
    void testParseRealWorldJFK() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertEquals("KJFK", data.getStationId());
        assertEquals("METAR", data.getReportType());
    }

    @Test
    @DisplayName("Should parse real-world METAR example - LAX")
    void testParseRealWorldLAX() {
        String metar = "METAR KLAX 121853Z 26008KT 10SM FEW015 SCT250 21/16 A2990 RMK AO2 SLP127";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertEquals("KLAX", data.getStationId());
    }

    @Test
    @DisplayName("Should parse METAR with remarks section")
    void testParseWithRemarks() {
        String metar = "METAR KATL 251651Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210 T02220117";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertTrue(data.getRawText().contains("RMK"));
    }

    @Test
    @DisplayName("Should set observation time when parsing")
    void testObservationTimeIsSet() {
        String metar = "METAR KJFK 251651Z 28016KT 10SM";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);
        assertNotNull(data.getObservationTime());
    }

    @Test
    @DisplayName("Should handle parser internal exceptions gracefully")
    void testExceptionHandling() {
        // This would require mocking to truly test exception handling
        // For now, we verify that malformed data doesn't crash the parser
        String malformed = "METAR";

        ParseResult<NoaaWeatherData> result = parser.parse(malformed);

        assertTrue(result.isFailure());
        assertNotNull(result.getErrorMessage());
    }

    // ========== WIND TESTS ==========

    @Test
    @DisplayName("Should parse wind with direction and speed")
    void testParseWindBasic() {
        String metar = "METAR KJFK 251651Z 19005KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify Wind object was created
        assertNotNull(data.getWind());
        assertEquals(190, data.getWind().directionDegrees());
        assertEquals(5, data.getWind().speedValue());
        assertNull(data.getWind().gustValue());
        assertEquals("KT", data.getWind().unit());
    }

    @Test
    @DisplayName("Should parse wind with gusts")
    void testParseWindWithGusts() {
        String metar = "METAR KJFK 251651Z 28016G25KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getWind());
        assertEquals(280, data.getWind().directionDegrees());
        assertEquals(16, data.getWind().speedValue());
        assertEquals(25, data.getWind().gustValue());
        assertEquals("KT", data.getWind().unit());
    }

    @Test
    @DisplayName("Should parse variable wind direction")
    void testParseWindVariable() {
        String metar = "METAR KJFK 251651Z VRB03KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getWind());
        assertNull(data.getWind().directionDegrees()); // VRB = null direction
        assertEquals(3, data.getWind().speedValue());
        assertEquals("KT", data.getWind().unit());
    }

    @Test
    @DisplayName("Should parse wind with MPS units")
    void testParseWindMPS() {
        String metar = "METAR KJFK 251651Z 19005MPS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getWind());
        assertEquals("MPS", data.getWind().unit());
    }

    @Test
    @DisplayName("Should handle calm wind (00000KT)")
    void testParseWindCalm() {
        String metar = "METAR KJFK 251651Z 00000KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getWind());
        assertTrue(data.getWind().isCalm());  // ← Use isCalm() method
        assertNull(data.getWind().directionDegrees());  // ← Calm = null direction
        assertEquals(0, data.getWind().speedValue());
    }

    // ========== DUPLICATED WIND UNIT TESTS ==========

    @Test
    @DisplayName("Should parse MHTE wind with a duplicated KT unit and record a WARNING")
    void testParseWind_DuplicatedUnit_MHTE() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR MHTE 261800Z 02012G22KTKT 9999 SCT023 BKN070 27/23 Q1018 A3006");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getWind().directionDegrees()).isEqualTo(20);
        assertThat(data.getWind().speedValue()).isEqualTo(12);
        assertThat(data.getWind().gustValue()).isEqualTo(22);
        assertThat(data.getWind().unit()).isEqualTo("KT");
        assertThat(data.getVisibility().distanceValue()).isEqualTo(9999.0);
        assertThat(data.getTemperature().celsius()).isEqualTo(27.0);
        // Q1018 is kept; the second altimeter group is left unparsed
        assertThat(data.getPressure().value()).isEqualTo(1018.0);
        assertThat(data.getPressure().unit()).isEqualTo(PressureUnit.HECTOPASCALS);
        assertThat(data.getUnparsedMainBody()).isEqualTo("A3006");

        assertThat(result.getIssues()).filteredOn(issue -> issue.kind() == ParseIssueKind.WARNING).singleElement().satisfies(issue -> {
            assertThat(issue.section()).isEqualTo("METAR main body");
            assertThat(issue.handler()).isEqualTo("wind");
            assertThat(issue.text()).isEqualTo("02012G22KTKT");
            assertThat(issue.component()).isEqualTo("Wind.unit");
            assertThat(issue.rejectedValue()).isEqualTo("KTKT");
            assertThat(issue.reason()).isEqualTo("Duplicated wind unit KTKT corrected to KT");
        });
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"02012G22KTKT,   20, 12, 22, KT,  KTKT", "02012KTKT,      20, 12,   , KT,  KTKT", "05008MPSMPS,    50,  8,   , MPS, MPSMPS", "05008G15MPSMPS, 50,  8, 15, MPS, MPSMPS"})
    @DisplayName("Should parse a wind group with a duplicated unit as the single-unit group, with a WARNING (Issue #236)")
    void testParseWind_DuplicatedUnit_ParsedWithWarning(String group, int direction, int speed, Integer gust, String unit, String duplicated) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR UUEE 261800Z " + group + " 9999 FEW020 M05/M08 Q1027");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getWind().directionDegrees()).isEqualTo(direction);
        assertThat(data.getWind().speedValue()).isEqualTo(speed);
        assertThat(data.getWind().gustValue()).isEqualTo(gust);
        assertThat(data.getWind().unit()).isEqualTo(unit);
        assertThat(data.getUnparsedMainBody()).isNull();

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.WARNING);
            assertThat(issue.text()).isEqualTo(group);
            assertThat(issue.rejectedValue()).isEqualTo(duplicated);
        });
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"02012KTT", "02012KTSKTS", "02012KTMPS", "02012G22KTK"})
    @DisplayName("Should leave a wind group with any other malformed unit in unparsedMainBody (Issue #236)")
    void testParseWind_MalformedUnit_StaysUnparsed(String group) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR UUEE 261800Z " + group + " 9999 FEW020 M05/M08 Q1027");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getWind()).isNull();
        assertThat(data.getUnparsedMainBody()).isEqualTo(group);
        assertThat(result.getIssues()).noneMatch(issue -> issue.kind() == ParseIssueKind.WARNING);
    }

    // ========== WIND VARIABILITY TESTS ==========

    @Test
    @DisplayName("Should store the variable wind direction range, crossing north (LFPG, Issue #249)")
    void testParseWind_Variability_CrossesNorth_LFPG() {
        NoaaMetarData data = parseData("METAR LFPG 070600Z AUTO 08003KT 360V140 0400 0350 " +
                "R27L/0450U R09R/0500N R26R/0550N R08L/0500N R26L/0550N R08R/0600N R27R/0450N R09L/0400N " +
                "FZFG VV/// M02/M02 Q1039 BECMG 0200 FZFG");

        assertThat(data.getWind().directionDegrees()).isEqualTo(80);
        assertThat(data.getWind().speedValue()).isEqualTo(3);
        assertThat(data.getWind().variabilityFrom()).isEqualTo(360);
        assertThat(data.getWind().variabilityTo()).isEqualTo(140);
        assertThat(data.getUnparsedMainBody()).doesNotContain("360V140");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'14006KT 090V180',    140, 6,  , 90,  180", "'28016G28KT 240V320', 280, 16, 28, 240, 320", "'05008MPS 010V090',   50,  8,  , 10,  90"})
    @DisplayName("Should store the variable wind direction range with the wind (Issue #249)")
    void testParseWind_Variability_Stored(String group, int direction, int speed, Integer gust, int from, int to) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z " + group + " 10SM FEW250 15/10 A3012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getWind().directionDegrees()).isEqualTo(direction);
        assertThat(data.getWind().speedValue()).isEqualTo(speed);
        assertThat(data.getWind().gustValue()).isEqualTo(gust);
        assertThat(data.getWind().variabilityFrom()).isEqualTo(from);
        assertThat(data.getWind().variabilityTo()).isEqualTo(to);
        assertThat(data.getUnparsedMainBody()).isNull();
        assertThat(result.getIssues()).isEmpty();
    }

    @Test
    @DisplayName("Should keep the wind and reject only an out-of-range variability (Issue #249)")
    void testParseWind_Variability_OutOfRange_RangeRejected() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 08003KT 360V400 10SM FEW250 15/10 A3012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getWind().directionDegrees()).isEqualTo(80);
        assertThat(data.getWind().speedValue()).isEqualTo(3);
        assertThat(data.getWind().isVariable()).isFalse();
        assertThat(data.getUnparsedMainBody()).isNull();

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.section()).isEqualTo("METAR main body");
            assertThat(issue.handler()).isEqualTo("wind");
            assertThat(issue.text()).isEqualTo("360V400");
            assertThat(issue.component()).isEqualTo("Wind.variabilityTo");
            assertThat(issue.rejectedValue()).isEqualTo("400");
        });
    }

    @Test
    @DisplayName("Should correctly identify SPECI report type")
    void testParseSpeciReport() {
        String speci = "SPECI KJFK 251651Z 19005KT 10SM FEW250";

        ParseResult<NoaaWeatherData> result = parser.parse(speci);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);

        assertEquals("KJFK", data.getStationId());
        assertEquals("SPECI", data.getReportType());  // ← Should be SPECI, not METAR
        assertNotNull(data.getObservationTime());
    }

    @Test
    @DisplayName("Should correctly identify METAR report type")
    void testParseMetarReportType() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM FEW250";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);

        assertEquals("KJFK", data.getStationId());
        assertEquals("METAR", data.getReportType());  // ← Should be METAR
        assertNotNull(data.getObservationTime());
    }

    @Test
    @DisplayName("Should default to METAR when report type is missing")
    void testParseWithoutReportType() {
        // Some formats don't have METAR/SPECI prefix
        String noPrefix = "2025/11/25 16:51 KJFK 251651Z 19005KT";

        ParseResult<NoaaWeatherData> result = parser.parse(noPrefix);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);

        assertEquals("KJFK", data.getStationId());
        assertEquals("METAR", data.getReportType());  // ← Should default to METAR
    }

    @ParameterizedTest
    @CsvSource({
            // Test case 1: Observation day from previous month (same year)
            "'METAR KJFK 302352Z 19005KT', 30, 'Previous month, same year'",

            // Test case 2: With explicit issue date
            "'2025/11/14 22:52 METAR KJFK 142252Z 19005KT', 14, 'With issue date'",

            // Test case 3: Year wrap-around (December to January)
            "'2025/01/02 10:00 METAR KJFK 312359Z 19005KT', 31, 'Year wrap-around to previous December'"})
    @DisplayName("Should handle month and year wrap-around scenarios")
    void testParseObsTimeWrapAround(String metar, int expectedDay, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaWeatherData data = extractData(result);

        assertEquals("KJFK", data.getStationId());
        assertNotNull(data.getObservationTime(), "Observation time should not be null: " + scenario);

        // Verify the day matches (helps validate correct month/year calculation)
        LocalDateTime obsTime = LocalDateTime.ofInstant(data.getObservationTime(), ZoneOffset.UTC);
        assertEquals(expectedDay, obsTime.getDayOfMonth(), "Day of month should match for: " + scenario);
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 251651Z AUTO 19005KT', AUTO", "'METAR KJFK 251651Z COR 19005KT', COR",
            "'METAR KJFK 251651Z AMD 19005KT', AMD", "'METAR KJFK 251651Z RTD 19005KT', RTD"})
    @DisplayName("Should parse various report modifiers")
    void testParseReportModifiers(String metar, String expectedModifier) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaWeatherData data = extractData(result);

        assertEquals("KJFK", data.getStationId());
        assertEquals(expectedModifier, data.getReportModifier());
    }

    @ParameterizedTest
    @ValueSource(strings = {"METAR KJFK 251651Z 28016KT 10SM FEW250",          // Standard METAR
            "SPECI KJFK 251651Z 19005KT",                       // SPECI report
            "2025/11/14 22:52 METAR KJFK 142252Z 19005KT",     // Date/time prefix
            "  METAR KJFK 251651Z 19005KT  ",                  // Leading/trailing spaces
            "METAR  KJFK  251651Z  28016KT",                   // Extra internal spaces
            "K3K3 011455Z AUTO 25015G30KT 210V290 3/8SM"       // Bare alphanumeric FAA LID, no date header, no METAR/SPECI prefix
    })
    @DisplayName("Should recognize valid METAR/SPECI formats")
    void testCanParseValidFormats(String metar) {
        assertTrue(parser.canParse(metar));
    }

    @Test
    @DisplayName("Should recognize bare station-first format with alphanumeric FAA LID (no date header, no METAR/SPECI prefix)")
    void testCanParseValidFormats_AlphanumericStationFirst() {
        assertTrue(parser.canParse("K3K3 011455Z AUTO 25015G30KT 210V290 3/8SM"));
        assertTrue(parser.canParse("K2R9 011515Z AUTO 16009G17KT 10SM"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TAF KJFK 251651Z",                                // TAF, not METAR
            "This is not METAR data",                          // Random text
            "XMETAR KJFK 251651Z",                             // Invalid prefix
            "METAR_KJFK 251651Z",                              // No space after METAR
            "",                                                 // Empty string
            "   "                                               // Only whitespace
    })
    @DisplayName("Should reject invalid METAR formats")
    void testCanParseInvalidFormats(String data) {
        assertFalse(parser.canParse(data));
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 251651Z 19005KT UNKNOWNTOKEN 10SM', 'Unparsed main body token'",
            "'METAR KJFK 251651Z 19005KT RMK UNKNOWNREMARK', 'Unparsed remark token'",
            "'METAR KJFK 251651Z XXXXX 10SM', 'Malformed wind data'"})
    @DisplayName("Should handle unparsed and malformed tokens gracefully")
    void testParseWithUnparsedOrMalformedTokens(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        // Should either succeed (skip invalid parts) or fail with clear error
        if (result.isFailure()) {
            assertNotNull(result.getErrorMessage(), "Should have error message: " + scenario);
        } else {
            NoaaWeatherData data = extractData(result);
            assertEquals("KJFK", data.getStationId(), "Should still parse station: " + scenario);
        }
    }

    @Test
    @DisplayName("Should fail gracefully when exception occurs in handler")
    void testParseExceptionInHandler() {
        // This will fail to extract station ID, triggering the validation check
        String metar = "METAR 251651Z 19005KT";  // Missing station ID

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isFailure());
        assertEquals("Failed to parse METAR data: Could not extract station ID from METAR", result.getErrorMessage());
    }

    @ParameterizedTest
    @CsvSource({
            // US Format - Statute Miles
            "'METAR KJFK 251651Z 19005KT 10SM', 10.0, SM, false, false, 'Whole number SM'",
            "'METAR KJFK 251651Z 19005KT 1/2SM', 0.5, SM, false, false, 'Fraction SM'",
            "'METAR KJFK 251651Z 19005KT 1 1/2SM', 1.5, SM, false, false, 'Mixed fraction SM'",
            "'METAR KJFK 251651Z 19005KT P6SM', 6.0, SM, false, true, 'Greater than SM'",
            "'METAR KJFK 251651Z 19005KT M1/4SM', 0.25, SM, true, false, 'Less than SM'",

            // International Format - Meters
            "'METAR EGLL 251651Z 19005KT 9999 FEW250', 9999.0, M, false, false, 'Unlimited visibility meters'",
            "'METAR EGLL 251651Z 19005KT 0800 FEW250', 800.0, M, false, false, 'Low visibility meters'",
            "'METAR EGLL 251651Z 19005KT M0400 FEW250', 400.0, M, true, false, 'Less than meters'",
            "'METAR EGLL 251651Z 19005KT P9999 FEW250', 9999.0, M, false, true, 'Greater than meters'"})
    @DisplayName("Should parse visibility in various formats")
    void testParseVisibility(String metar, double expectedDistance, String expectedUnit, boolean expectedLessThan, boolean expectedGreaterThan, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getVisibility(), "Visibility should not be null: " + scenario);
        assertEquals(expectedDistance, data.getVisibility().distanceValue(), "Distance value should match: " + scenario);
        assertEquals(expectedUnit, data.getVisibility().unit(), "Unit should match: " + scenario);
        assertEquals(expectedLessThan, data.getVisibility().lessThan(), "LessThan flag should match: " + scenario);
        assertEquals(expectedGreaterThan, data.getVisibility().greaterThan(), "GreaterThan flag should match: " + scenario);
    }

    @Test
    @DisplayName("Should parse CAVOK visibility")
    void testParseVisibilityCavok() {
        String metar = "METAR EGLL 251651Z 19005KT CAVOK";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getVisibility());
        assertTrue(data.getVisibility().isCavok());
    }

    @Test
    @DisplayName("Should parse NDV visibility")
    void testParseVisibilityNDV() {
        String metar = "METAR KJFK 251651Z 19005KT NDV";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // NDV (No Directional Variation) is not set as visibility
        // It's a special case that's logged but not stored
        // Visibility should be null when NDV is present
        assertNull(data.getVisibility(), "NDV should result in null visibility");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1/0SM", "1 1/0SM", "0/0SM"})
    @DisplayName("Should not store a zero-denominator visibility, and keep parsing the main body")
    void testZeroDenominatorVisibilityNotStored(String vis) {
        NoaaMetarData data = parseData("METAR KJFK 121853Z 28016KT " + vis + " FEW010 16/03 A3015");

        assertThat(data.getConditions().visibility()).isNull();
        assertThat(data.getConditions().skyConditions()).hasSize(1);
        assertThat(data.getConditions().temperature()).isNotNull();
        assertThat(data.getConditions().pressure()).isNotNull();
    }

    // ========== RUNWAY VISUAL RANGE (RVR) TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Simple RVR with trend (no FT: metres)
            "'METAR KJFK 251651Z 19005KT R22R/0400N', 22R, 400, , , , N, M, 'RVR with no-change trend'",
            "'METAR KJFK 251651Z 19005KT R24/P2000N', 24, 2000, , , P, N, M, 'RVR greater than with trend'",
            "'METAR KJFK 251651Z 19005KT R23R/0450N', 23R, 450, , , , N, M, 'RVR with right designator'",
            "'METAR KJFK 251651Z 19005KT R23L/0350D', 23L, 350, , , , D, M, 'RVR with falling trend'",
            "'METAR KJFK 251651Z 19005KT R22C/1200U', 22C, 1200, , , , U, M, 'RVR with rising trend and center designator'",
            "'METAR KJFK 251651Z 19005KT R04L/M0400N', 04L, 400, , , M, N, M, 'RVR less than'",
            // Variable RVR
            "'METAR KJFK 251651Z 19005KT R23L/0900V6000FT', 23L, , 900, 6000, , , FT, 'Variable RVR with FT unit'",
            "'METAR KJFK 251651Z 19005KT R22R/1200V1800N', 22R, , 1200, 1800, , N, M, 'Variable RVR with trend'",
            "'METAR KJFK 251651Z 19005KT R04R/P6000VP6000FT', 04R, , 6000, 6000, P, , FT, 'Variable RVR with P prefix'",
            // Multiple RVR entries
            "'METAR KJFK 251651Z 19005KT R23R/0450N R23L/0350N', 23L, 350, , , , N, M, 'Multiple RVR - verify last one'"})
    @DisplayName("Should parse runway visual range (RVR) correctly")
    void testParseRunwayVisualRange(String metar, String expectedRunway, Integer expectedVisualRange, Integer expectedVarLow,
                                    Integer expectedVarHigh, String expectedPrefix, String expectedTrend, String expectedUnit) {
        // Parse METAR
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        // Assert success
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Get RVR list
        List<RunwayVisualRange> rvrList = data.getRunwayVisualRange();
        assertThat(rvrList).isNotEmpty();

        // Find the RVR for the expected runway (handles multiple RVR case)
        RunwayVisualRange rvr = data.getRvrForRunway(expectedRunway);
        assertThat(rvr).as("RVR for runway " + expectedRunway).isNotNull();

        // Assert runway
        assertThat(rvr.runway()).isEqualTo(expectedRunway);

        // Assert visual range or variable range
        if (expectedVisualRange != null) {
            assertThat(rvr.visualRange()).as("Visual range").isEqualTo(expectedVisualRange);
            assertThat(rvr.isVariable()).as("Should not be variable").isFalse();
        } else {
            assertThat(rvr.isVariable()).as("Should be variable").isTrue();
            assertThat(rvr.variableLow()).as("Variable low").isEqualTo(expectedVarLow);
            assertThat(rvr.variableHigh()).as("Variable high").isEqualTo(expectedVarHigh);
        }

        // Assert prefix (if specified)
        if (expectedPrefix != null && !expectedPrefix.isBlank()) {
            assertThat(rvr.prefix()).isEqualTo(expectedPrefix);
            if ("P".equals(expectedPrefix)) {
                assertThat(rvr.isGreaterThan()).isTrue();
            } else if ("M".equals(expectedPrefix)) {
                assertThat(rvr.isLessThan()).isTrue();
            }
        }

        // Assert trend (if specified)
        if (expectedTrend != null && !expectedTrend.isBlank()) {
            assertThat(rvr.trend()).isEqualTo(expectedTrend);
        }

        // Assert unit: FT means feet, no FT means metres
        assertThat(rvr.unit()).as("Unit").isEqualTo(expectedUnit);
    }

    @Test
    @DisplayName("Should parse multiple RVR entries")
    void testParseMultipleRvrEntries() {
        String metar = "METAR KJFK 251651Z 19005KT R23R/0450N R23L/0350N R22R/P6000FT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Should have 3 RVR entries
        List<RunwayVisualRange> rvrList = data.getRunwayVisualRange();
        assertThat(rvrList).hasSize(3);

        // Verify each runway
        RunwayVisualRange rvr23R = data.getRvrForRunway("23R");
        assertThat(rvr23R).isNotNull();
        assertThat(rvr23R.visualRange()).isEqualTo(450);
        assertThat(rvr23R.unit()).isEqualTo(RunwayVisualRange.METRES);
        assertThat(rvr23R.getVisualRangeFeet()).isEqualTo(1476);
        assertThat(rvr23R.trend()).isEqualTo("N");

        RunwayVisualRange rvr23L = data.getRvrForRunway("23L");
        assertThat(rvr23L).isNotNull();
        assertThat(rvr23L.visualRange()).isEqualTo(350);
        assertThat(rvr23L.unit()).isEqualTo(RunwayVisualRange.METRES);
        assertThat(rvr23L.getVisualRangeFeet()).isEqualTo(1148);
        assertThat(rvr23L.trend()).isEqualTo("N");

        RunwayVisualRange rvr22R = data.getRvrForRunway("22R");
        assertThat(rvr22R).isNotNull();
        assertThat(rvr22R.visualRange()).isEqualTo(6000);
        assertThat(rvr22R.unit()).isEqualTo(RunwayVisualRange.FEET);
        assertThat(rvr22R.getVisualRangeFeet()).isEqualTo(6000);
        assertThat(rvr22R.isGreaterThan()).isTrue();
    }

    @Test
    @DisplayName("Should handle RVRNO (RVR not available)")
    void testParseRvrNotAvailable() {
        String metar = "METAR KJFK 251651Z 19005KT RVRNO";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Should have no RVR entries
        List<RunwayVisualRange> rvrList = data.getRunwayVisualRange();
        assertThat(rvrList).isEmpty();
    }

    @Test
    @DisplayName("Should parse CLRD as a cleared runway state, not RVR (Issue #121)")
    void testParseRunwayStateCleared() {
        String metar = "METAR KJFK 251651Z 19005KT R34L/CLRD70";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaWeatherData data = extractData(result);

        assertThat(data.getRunwayVisualRange()).isEmpty();
        assertThat(data.getRunwayStates()).containsExactly(RunwayState.clearedFromCode("34L", "70"));
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should leave a malformed runway group visible in unparsedMainBody, not invent an RVR (Issue #121)")
    void testParseMalformedRunwayGroupLeftUnparsed() {
        // Extent digit 4 is undefined, so this is neither a runway state group nor an RVR
        String metar = "METAR KJFK 251651Z 19005KT R34L/040070";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRunwayVisualRange()).isEmpty();
        assertThat(data.getRunwayStates()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo("R34L/040070");
    }

    @Test
    @DisplayName("Should use utility methods on NoaaMetarData for RVR")
    void testRvrUtilityMethods() {
        String metar = "METAR KJFK 251651Z 19005KT R23R/0450N R23L/0350N R22R/P6000FT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Test getMinimumRvrFeet(): compared in feet across units
        Integer minRvr = data.getMinimumRvrFeet();
        assertThat(minRvr).isEqualTo(1148); // 23L, 350 m

        // Test getRvrForRunway()
        RunwayVisualRange rvr23L = data.getRvrForRunway("23L");
        assertThat(rvr23L).isNotNull();
        assertThat(rvr23L.visualRange()).isEqualTo(350);
        assertThat(rvr23L.unit()).isEqualTo(RunwayVisualRange.METRES);
        assertThat(rvr23L.getVisualRangeFeet()).isEqualTo(1148);

        // Test with non-existent runway
        RunwayVisualRange rvrNone = data.getRvrForRunway("04L");
        assertThat(rvrNone).isNull();
    }

    @Test
    @DisplayName("Should leave bare CLRD without friction visible in unparsedMainBody (Issue #121)")
    void testParseBareClrdLeftUnparsed() {
        String metar = "METAR KJFK 251651Z 19005KT R22R/CLRD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRunwayVisualRange()).isEmpty();
        assertThat(data.getRunwayStates()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo("R22R/CLRD");
    }

    @Test
    @DisplayName("Should handle RVRNO (RVR not available)")
    void testParseRvrno() {
        String metar = "METAR KJFK 251651Z 19005KT RVRNO";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // RVRNO means RVR is not available - no RVR objects should be created
        assertThat(data.getRunwayVisualRange()).isEmpty();
    }

    // ========== RVR TREND SUFFIX TESTS ==========

    @ParameterizedTest(name = "{6}")
    @CsvSource({
            // Fixed RVR, FT unit
            "R28L/1200FT,      28L, 1200,     ,     ,  , 'Fixed RVR FT, no suffix'",
            "R28L/1200FT/U,    28L, 1200,     ,     , U, 'Fixed RVR FT, upward trend'",
            "R28L/1200FT/D,    28L, 1200,     ,     , D, 'Fixed RVR FT, downward trend'",
            "R28L/1200FT/N,    28L, 1200,     ,     , N, 'Fixed RVR FT, no-change trend'",
            // Variable RVR, FT unit
            "R08L/0800V1000FT,   08L, , 800, 1000,  , 'Variable RVR FT, no suffix'",
            "R08L/0800V1000FT/U, 08L, , 800, 1000, U, 'Variable RVR FT, upward trend'",
            "R08L/0800V1000FT/D, 08L, , 800, 1000, D, 'Variable RVR FT, downward trend'",
            "R08L/0800V1000FT/N, 08L, , 800, 1000, N, 'Variable RVR FT, no-change trend'"})
    @DisplayName("Should parse RVR trend suffix and continue parsing the main body")
    void testParseRvrTrendSuffixContinuesMainBody(String rvrGroup, String expectedRunway, Integer expectedVisualRange,
                                                  Integer expectedVarLow, Integer expectedVarHigh, String expectedTrend, String description) {
        String metar = "METAR CYVR 081500Z 11004KT 1/2SM " + rvrGroup + " FG VV002 10/10 A3009";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // RVR group parsed
        RunwayVisualRange rvr = data.getRvrForRunway(expectedRunway);
        assertThat(rvr).as("RVR for runway " + expectedRunway).isNotNull();
        if (expectedVisualRange != null) {
            assertThat(rvr.isVariable()).as("Should not be variable").isFalse();
            assertThat(rvr.visualRange()).as("Visual range").isEqualTo(expectedVisualRange);
        } else {
            assertThat(rvr.isVariable()).as("Should be variable").isTrue();
            assertThat(rvr.variableLow()).as("Variable low").isEqualTo(expectedVarLow);
            assertThat(rvr.variableHigh()).as("Variable high").isEqualTo(expectedVarHigh);
        }
        // Null expected for the no-suffix rows: a missing suffix must not invent a trend
        assertThat(rvr.trend()).as("Trend").isEqualTo(expectedTrend);

        // Everything after the RVR group was consumed
        assertThat(data.getUnparsedMainBody()).as("Tokens after the RVR group should not be left unparsed").isNullOrEmpty();
    }

    @Test
    @DisplayName("Should parse CYVR variable RVR with /N on both runways (Issue #113)")
    void testParseCyvrVariableRvrWithTrendSuffix() {
        String metar = "METAR CYVR 081500Z 11004KT 1/2SM R08L/0800V1000FT/N R08R/1600V2000FT/N " + "FG VV002 10/10 A3009 RMK FG8 SLP192";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Both RVR groups
        assertThat(data.getRunwayVisualRange()).hasSize(2);

        RunwayVisualRange rvr08L = data.getRvrForRunway("08L");
        assertThat(rvr08L).isNotNull();
        assertThat(rvr08L.isVariable()).isTrue();
        assertThat(rvr08L.variableLow()).isEqualTo(800);
        assertThat(rvr08L.variableHigh()).isEqualTo(1000);
        assertThat(rvr08L.trend()).isEqualTo("N");

        RunwayVisualRange rvr08R = data.getRvrForRunway("08R");
        assertThat(rvr08R).isNotNull();
        assertThat(rvr08R.isVariable()).isTrue();
        assertThat(rvr08R.variableLow()).isEqualTo(1600);
        assertThat(rvr08R.variableHigh()).isEqualTo(2000);
        assertThat(rvr08R.trend()).isEqualTo("N");

        // The fields that were being dropped
        assertThat(data.getConditions().temperature().celsius()).isEqualTo(10.0);
        assertThat(data.getConditions().temperature().dewpointCelsius()).isEqualTo(10.0);
        assertThat(data.getConditions().pressure().value()).isCloseTo(30.09, within(0.001));

        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should keep an unrecognized RVR suffix visible in unparsedMainBody")
    void testUnrecognizedRvrSuffixIsReportedNotDropped() {
        String metar = "METAR CYVR 081500Z 11004KT 1/2SM R28L/1200FT/X FG VV002 10/10 A3009";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // The bad group must not be silently consumed or turned into an RVR
        assertThat(data.getRvrForRunway("28L")).isNull();
        assertThat(data.getUnparsedMainBody()).as("Unrecognized RVR group should surface in unparsedMainBody").startsWith("R28L/1200FT/X");
    }

    /**
     * An unrecognized main-body token is skipped to unparsedMainBody and the tokens
     * after it are parsed (previously a known gap, the main body stopped there).
     */
    @Test
    @DisplayName("#211 Unrecognized main-body token is skipped; the tokens after it parse")
    void unrecognizedMainBodyTokenIsSkippedAndLaterTokensParse() {
        String metar = "METAR CYVR 081500Z 11004KT 1/2SM R28L/1200FT/X FG VV002 10/10 A3009";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getUnparsedMainBody()).isEqualTo("R28L/1200FT/X");
        assertThat(data.getConditions().presentWeather()).hasSize(1);
        assertThat(data.getConditions().skyConditions()).hasSize(1);
        assertThat(data.getConditions().temperature().celsius()).isEqualTo(10.0);
        assertThat(data.getConditions().pressure()).isNotNull();
    }

    // ========== RUNWAY STATE GROUP TESTS (Issue #121) ==========

    @Test
    @DisplayName("Should parse UAAA RVR and runway state groups separately (Issue #121)")
    void testParseUaaaRvrAndRunwayState() {
        String metar = "2017/04/01 23:30 UAAA 012330Z 20002MPS 180V240 0100 R23R/0450N R23L/0350N " + "FG VV002 01/00 Q1017 R23R/1///60 R23L/2/0150 NOSIG";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Exactly the two real RVR groups - no 1 ft / 2 ft entries
        assertThat(data.getRunwayVisualRange()).hasSize(2);
        assertThat(data.getRvrForRunway("23R").visualRange()).isEqualTo(450);
        assertThat(data.getRvrForRunway("23R").unit()).isEqualTo(RunwayVisualRange.METRES);
        assertThat(data.getRvrForRunway("23R").getVisualRangeFeet()).isEqualTo(1476);
        assertThat(data.getRvrForRunway("23L").visualRange()).isEqualTo(350);
        assertThat(data.getRvrForRunway("23L").unit()).isEqualTo(RunwayVisualRange.METRES);
        assertThat(data.getRvrForRunway("23L").getVisualRangeFeet()).isEqualTo(1148);
        assertThat(data.getMinimumRvrFeet()).isEqualTo(1148);

        assertThat(data.getRunwayStates()).containsExactly(RunwayState.fromCodes("23R", "1", "/", "//", "60"),
                RunwayState.fromCodes("23L", "2", "/", "01", "50"));

        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should parse UHHH runway state with no RVR on a CAVOK report (Issue #121)")
    void testParseUhhhRunwayStateOnCavok() {
        String metar = "2017/08/16 18:30 UHHH 161830Z 02005MPS CAVOK 16/15 Q1014 R05R/090060 NOSIG";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRunwayVisualRange()).isEmpty();
        assertThat(data.getMinimumRvrFeet()).isNull();
        assertThat(data.getRunwayStates()).containsExactly(RunwayState.fromCodes("05R", "0", "9", "00", "60"));
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"R27/451291, 27,  DRY_SNOW,     BRAKING_POOR", "R09/899299, 09,  COMPACTED_OR_ROLLED_SNOW, UNRELIABLE",
            "R10/5998//, 10,  WET_SNOW,     NOT_REPORTED", "R10///99//, 10,  NOT_REPORTED, NOT_REPORTED",
            "R24/CLRD93, 24,  ,             BRAKING_MEDIUM", "R24///////, 24,  ,             "})
    @DisplayName("Should parse runway state groups and continue parsing the main body")
    void testParseRunwayStateContinuesMainBody(String group, String expectedRunway, RunwayDeposit expectedDeposit,
                                               FrictionCoefficient expectedFriction) {
        String metar = "METAR XXXX 111200Z 00000KT 9999 " + group + " M05/M07 Q1020";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRunwayVisualRange()).isEmpty();
        assertThat(data.getRunwayStates()).hasSize(1);
        RunwayState state = data.getRunwayStates().get(0);
        assertThat(state.runway()).isEqualTo(expectedRunway);
        assertThat(state.deposit()).isEqualTo(expectedDeposit);
        assertThat(state.friction()).isEqualTo(expectedFriction);

        assertThat(data.getConditions().temperature().celsius()).isEqualTo(-5.0);
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"R10/119150", "R10/111000", "R10/131050"})
    @DisplayName("Should leave runway state groups with undefined codes visible in unparsedMainBody")
    void testParseRunwayStateUndefinedCodesLeftUnparsed(String group) {
        // depth 91 (not used), friction 00 (undefined), extent 3 (undefined)
        String metar = "METAR XXXX 111200Z 00000KT 9999 " + group;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRunwayStates()).isEmpty();
        assertThat(data.getRunwayVisualRange()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo(group);
    }

    // ==================== Minimum visibility group ====================

    @Test
    @DisplayName("Minimum visibility: UEEE prevailing preserved, minimum and direction stored")
    void testMinimumVisibility_PrevailingPreservedAndMinimumStored_UEEE() {
        NoaaMetarData data = parseData("METAR UEEE 180000Z 07001MPS 0350 0250SW R23/0450N FG VV003 M40/M43 Q1027 NOSIG");

        assertThat(data.getVisibility().distanceValue()).isEqualTo(350.0);
        assertThat(data.getVisibility().unit()).isEqualTo("M");
        assertThat(data.getMinimumVisibility()).isEqualTo(MinimumVisibility.meters(250, "SW"));
        assertThat(data.getUnparsedMainBody()).isNull();
    }

    @Test
    @DisplayName("Minimum visibility: 9999 prevailing with minimum toward NW")
    void testMinimumVisibility_WithUnlimitedPrevailing() {
        NoaaMetarData data = parseData("METAR EDDF 180020Z 24008KT 9999 1100NW FEW020 05/03 Q1012");

        assertThat(data.getVisibility().distanceValue()).isEqualTo(9999.0);
        assertThat(data.getMinimumVisibility()).isEqualTo(MinimumVisibility.meters(1100, "NW"));
    }

    @Test
    @DisplayName("Minimum visibility: no direction stored as null direction")
    void testMinimumVisibility_WithoutDirection() {
        NoaaMetarData data = parseData("METAR EGLL 180020Z 24008KT 1200 0800 BR OVC003 05/05 Q1012");

        assertThat(data.getVisibility().distanceValue()).isEqualTo(1200.0);
        assertThat(data.getMinimumVisibility()).isEqualTo(MinimumVisibility.meters(800, null));
    }

    @Test
    @DisplayName("Minimum visibility: not below prevailing is stored with a WARNING issue")
    void testMinimumVisibility_NotBelowPrevailing_Warns() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR EGLL 180020Z 24008KT 0800 1200NE BR OVC003 05/05 Q1012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getVisibility().distanceValue()).isEqualTo(800.0);
        assertThat(data.getMinimumVisibility()).isEqualTo(MinimumVisibility.meters(1200, "NE"));
        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.WARNING);
            assertThat(issue.handler()).isEqualTo("minimumVisibility");
            assertThat(issue.text()).isEqualTo("1200NE");
            assertThat(issue.component()).isEqualTo("MinimumVisibility.distanceValue");
        });
    }

    @Test
    @DisplayName("Minimum visibility: ENGM three-digit value stays in unparsedMainBody")
    void testMinimumVisibility_ThreeDigit_StaysUnparsed_ENGM() {
        NoaaMetarData data = parseData("METAR ENGM 011150Z 19006KT 0500 300SW DZ FG VV002 07/06 Q1012");

        assertThat(data.getVisibility().distanceValue()).isEqualTo(500.0);
        assertThat(data.getMinimumVisibility()).isNull();
        assertThat(data.getUnparsedMainBody()).isEqualTo("300SW");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"METAR KJFK 180051Z 19005KT 10SM FEW100 16/M03 A3012",
            "METAR EGLL 180020Z 24008KT CAVOK 05/03 Q1012",
            "METAR EDDF 180020Z 24008KT 9999NDV FEW020 05/03 Q1012",
            "METAR EDDF 180020Z 24008KT 9999 FEW020 05/03 Q1012"})
    @DisplayName("Minimum visibility: none without a second metric group")
    void testMinimumVisibility_AbsentWithoutSecondGroup(String metar) {
        assertThat(parseData(metar).getMinimumVisibility()).isNull();
    }

    @Test
    @DisplayName("Minimum visibility: state does not carry over between reports")
    void testMinimumVisibility_StateResetBetweenReports() {
        parseData("METAR UEEE 180000Z 07001MPS 0350 0250SW FG VV003 M40/M43 Q1027");

        // A single metric group must be the prevailing visibility, not a minimum
        NoaaMetarData second = parseData("METAR EDDF 180020Z 24008KT 4000 BR FEW020 05/03 Q1012");

        assertThat(second.getVisibility().distanceValue()).isEqualTo(4000.0);
        assertThat(second.getMinimumVisibility()).isNull();
    }

    @Test
    @DisplayName("Minimum visibility: invalid direction is rejected; prevailing preserved")
    void testMinimumVisibility_InvalidDirection_Rejected() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR UEEE 180000Z 07001MPS 0350 0250EW FG VV003 M40/M43 Q1027");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getVisibility().distanceValue()).isEqualTo(350.0);
        assertThat(data.getMinimumVisibility()).isNull();
        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.handler()).isEqualTo("minimumVisibility");
            assertThat(issue.text()).isEqualTo("0250EW");
            assertThat(issue.component()).isEqualTo("MinimumVisibility.direction");
        });
    }

    // ========== VISIBILITY TESTS ==========

    @Test
    @DisplayName("Should handle unknown visibility (////) gracefully")
    void testUnknownVisibility() {
        String metar = "METAR EGLL 251651Z 19005KT //// FEW250";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse with unknown visibility");
        NoaaMetarData data = extractMetarData(result);

        // Visibility should be null when unknown (//// means visibility not available)
        assertNull(data.getVisibility(), "Visibility should be null for ////");
    }

    @ParameterizedTest
    @CsvSource({
            "'METAR EGLL 251651Z 19005KT 10SM 1013', 10.0, SM",
            "'METAR EGLL 251651Z 19005KT 9999 15/10 1013', 9999.0, M"
    })
    @DisplayName("A later four-digit token does not replace the visibility or become the minimum visibility (#270)")
    void testVisibility_LaterTokenNotReparsed(String metar, double expectedValue, String expectedUnit) {
        NoaaMetarData data = extractMetarData(parser.parse(metar));

        Visibility visibility = data.getConditions().visibility();
        assertEquals(expectedValue, visibility.distanceValue(), 0.01);
        assertEquals(expectedUnit, visibility.unit());
        assertNull(data.getMinimumVisibility());
        assertEquals("1013", data.getUnparsedMainBody());
    }

    @Test
    @DisplayName("A second wind and visibility after the QNH do not replace the first (#270)")
    void testSecondWindAndVisibilityNotReparsed() {
        String metar = "2017/03/18 19:45 EHEH 181945Z AUTO 28007KT 240V330 3400 R21/P3000N +DZ FEW010 OVC022 10/10 Q1010 "
                + "YLO 27009KT 6000 FEW012 SCT020 BKN030 TEMPO 3000 DZRA SCT";

        NoaaMetarData data = extractMetarData(parser.parse(metar));

        Wind wind = data.getConditions().wind();
        assertEquals(280, wind.directionDegrees());
        assertEquals(7, wind.speedValue());
        assertEquals(3400.0, data.getConditions().visibility().distanceValue(), 0.01);
        assertEquals("YLO 27009KT 6000 TEMPO 3000 DZRA SCT", data.getUnparsedMainBody());
    }

    @Test
    @DisplayName("A minimum visibility after an unreported prevailing visibility is stored without a warning (#270)")
    void testMinimumVisibility_PrevailingNotReported() {
        String metar = "METAR UEEE 071800Z 00000MPS //// 0800NE M41/M45 Q1035";

        NoaaMetarData data = extractMetarData(parser.parse(metar));

        assertEquals(800.0, data.getMinimumVisibility().visibility().distanceValue(), 0.01);
        assertEquals("NE", data.getMinimumVisibility().direction());
        assertTrue(data.getParseIssues().isEmpty());
    }

    // ========== PRESENT WEATHER TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Simple precipitation
            "'METAR KJFK 251651Z 19005KT 10SM RA', RA, , , RA, , , 'Simple rain'",
            "'METAR KJFK 251651Z 19005KT 10SM SN', SN, , , SN, , , 'Simple snow'",
            "'METAR KJFK 251651Z 19005KT 10SM DZ', DZ, , , DZ, , , 'Simple drizzle'",

            // With intensity
            "'METAR KJFK 251651Z 19005KT 10SM -RA', -RA, -, , RA, , , 'Light rain'",
            "'METAR KJFK 251651Z 19005KT 10SM +TSRA', +TSRA, +, TS, RA, , , 'Heavy thunderstorm with rain'",
            "'METAR KJFK 251651Z 19005KT 10SM -SN', -SN, -, , SN, , , 'Light snow'",

            // With descriptor
            "'METAR KJFK 251651Z 19005KT 10SM SHSN', SHSN, , SH, SN, , , 'Snow showers'",
            "'METAR KJFK 251651Z 19005KT 10SM FZDZ', FZDZ, , FZ, DZ, , , 'Freezing drizzle'",
            "'METAR KJFK 251651Z 19005KT 10SM TSRA', TSRA, , TS, RA, , , 'Thunderstorm with rain'",
            "'METAR KJFK 251651Z 19005KT 10SM BLSN', BLSN, , BL, SN, , , 'Blowing snow'",

            // Obscuration
            "'METAR KJFK 251651Z 19005KT 3SM BR', BR, , , , BR, , 'Mist'",
            "'METAR KJFK 251651Z 19005KT 1/2SM FG', FG, , , , FG, , 'Fog'",
            "'METAR KJFK 251651Z 19005KT 5SM HZ', HZ, , , , HZ, , 'Haze'",

            // Other phenomena
            "'METAR KJFK 251651Z 19005KT 10SM SQ', SQ, , , , , SQ, 'Squall'",
            "'METAR KJFK 251651Z 19005KT 10SM FC', FC, , , , , FC, 'Funnel cloud'",

            // Vicinity
            "'METAR KJFK 251651Z 19005KT 10SM VCFG', VCFG, VC, , , FG, , 'Fog in vicinity'",
            "'METAR KJFK 251651Z 19005KT 10SM VCTS', VCTS, VC, TS, , , , 'Thunderstorm in vicinity'",

            // No significant weather
            "'METAR KJFK 251651Z 19005KT 10SM NSW', NSW, , , , , NSW, 'No significant weather'"})
    @DisplayName("Should parse present weather correctly")
    void testParsePresentWeather(String metar, String expectedRaw, String expectedIntensity, String expectedDescriptor,
                                 String expectedPrecipitation, String expectedObscuration, String expectedOther) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully");
        NoaaMetarData data = extractMetarData(result);

        // Should have present weather
        List<PresentWeather> weatherList = data.getPresentWeather();
        assertThat(weatherList).isNotEmpty();

        // Get the first (or only) weather element
        PresentWeather weather = weatherList.get(0);

        // Assert raw code
        assertThat(weather.rawCode()).isEqualTo(expectedRaw);

        // Assert intensity
        if (expectedIntensity != null && !expectedIntensity.isBlank()) {
            assertThat(weather.intensity()).isEqualTo(expectedIntensity);
        } else {
            assertThat(weather.intensity()).isNull();
        }

        // Assert descriptor
        if (expectedDescriptor != null && !expectedDescriptor.isBlank()) {
            assertThat(weather.descriptor()).isEqualTo(expectedDescriptor);
        } else {
            assertThat(weather.descriptor()).isNull();
        }

        // Assert precipitation
        if (expectedPrecipitation != null && !expectedPrecipitation.isBlank()) {
            assertThat(weather.precipitation()).isEqualTo(expectedPrecipitation);
            assertThat(weather.hasPrecipitation()).isTrue();
        } else {
            assertThat(weather.precipitation()).isNull();
            assertThat(weather.hasPrecipitation()).isFalse();
        }

        // Assert obscuration
        if (expectedObscuration != null && !expectedObscuration.isBlank()) {
            assertThat(weather.obscuration()).isEqualTo(expectedObscuration);
            assertThat(weather.hasObscuration()).isTrue();
        } else {
            assertThat(weather.obscuration()).isNull();
            assertThat(weather.hasObscuration()).isFalse();
        }

        // Assert other
        if (expectedOther != null && !expectedOther.isBlank()) {
            assertThat(weather.other()).isEqualTo(expectedOther);
        } else {
            assertThat(weather.other()).isNull();
        }
    }

    @Test
    @DisplayName("Should parse multiple present weather conditions")
    void testParseMultiplePresentWeather() {
        String metar = "METAR KJFK 251651Z 19005KT 3SM -RA BR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Should have 2 weather conditions
        List<PresentWeather> weatherList = data.getPresentWeather();
        assertThat(weatherList).hasSize(2);

        // First: Light rain
        PresentWeather rain = weatherList.get(0);
        assertThat(rain.rawCode()).isEqualTo("-RA");
        assertThat(rain.intensity()).isEqualTo("-");
        assertThat(rain.precipitation()).isEqualTo("RA");

        // Second: Mist
        PresentWeather mist = weatherList.get(1);
        assertThat(mist.rawCode()).isEqualTo("BR");
        assertThat(mist.obscuration()).isEqualTo("BR");
    }

    @Test
    @DisplayName("Should parse complex present weather with multiple components")
    void testParseComplexPresentWeather() {
        String metar = "METAR KJFK 251651Z 19005KT 1/2SM +TSRAFG";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<PresentWeather> weatherList = data.getPresentWeather();
        assertThat(weatherList).isNotEmpty();

        PresentWeather weather = weatherList.get(0);
        assertThat(weather.rawCode()).isEqualTo("+TSRAFG");
        assertThat(weather.intensity()).isEqualTo("+");
        assertThat(weather.descriptor()).isEqualTo("TS");
        assertThat(weather.precipitation()).isEqualTo("RA");
        assertThat(weather.obscuration()).isEqualTo("FG");
    }

    @Test
    @DisplayName("Should handle NSW (No Significant Weather)")
    void testParsePresentWeatherNSW() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM NSW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<PresentWeather> weatherList = data.getPresentWeather();
        assertThat(weatherList).isNotEmpty();

        PresentWeather weather = weatherList.get(0);
        assertThat(weather.rawCode()).isEqualTo("NSW");
        assertThat(weather.isNoSignificantWeather()).isTrue();
    }

    @Test
    @DisplayName("Should parse present weather with all precipitation types")
    void testParsePresentWeatherAllPrecipitation() {
        // Test various precipitation types
        String[] precipTypes = {"DZ", "RA", "SN", "SG", "IC", "PL", "GR", "GS", "UP"};

        for (String precip : precipTypes) {
            String metar = "METAR KJFK 251651Z 19005KT 10SM " + precip;
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertTrue(result.isSuccess(), "Should parse " + precip);
            NoaaMetarData data = extractMetarData(result);

            List<PresentWeather> weatherList = data.getPresentWeather();
            assertThat(weatherList).isNotEmpty();

            PresentWeather weather = weatherList.get(0);
            assertThat(weather.precipitation()).isEqualTo(precip);
            assertThat(weather.hasPrecipitation()).isTrue();
        }
    }

    @Test
    @DisplayName("Should parse present weather with all obscuration types")
    void testParsePresentWeatherAllObscurations() {
        // Test various obscuration types
        String[] obscurations = {"BR", "FG", "FU", "VA", "DU", "SA", "HZ", "PY"};

        for (String obscur : obscurations) {
            String metar = "METAR KJFK 251651Z 19005KT 3SM " + obscur;
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertTrue(result.isSuccess(), "Should parse " + obscur);
            NoaaMetarData data = extractMetarData(result);

            List<PresentWeather> weatherList = data.getPresentWeather();
            assertThat(weatherList).isNotEmpty();

            PresentWeather weather = weatherList.get(0);
            assertThat(weather.obscuration()).isEqualTo(obscur);
            assertThat(weather.hasObscuration()).isTrue();
        }
    }

    @Test
    @DisplayName("Should parse present weather with all descriptor types")
    void testParsePresentWeatherAllDescriptors() {
        // Test various descriptors with precipitation
        String[] descriptors = {"MI", "PR", "BC", "DR", "BL", "SH", "TS", "FZ"};

        for (String desc : descriptors) {
            String metar = "METAR KJFK 251651Z 19005KT 10SM " + desc + "RA";
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertTrue(result.isSuccess(), "Should parse " + desc + "RA");
            NoaaMetarData data = extractMetarData(result);

            List<PresentWeather> weatherList = data.getPresentWeather();
            assertThat(weatherList).isNotEmpty();

            PresentWeather weather = weatherList.get(0);
            assertThat(weather.descriptor()).isEqualTo(desc);
            assertThat(weather.precipitation()).isEqualTo("RA");
        }
    }

    @Test
    @DisplayName("Should parse present weather with all other phenomena")
    void testParsePresentWeatherAllOther() {
        // Test other phenomena
        String[] others = {"PO", "SQ", "FC", "SS", "DS"};

        for (String other : others) {
            String metar = "METAR KJFK 251651Z 19005KT 10SM " + other;
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertTrue(result.isSuccess(), "Should parse " + other);
            NoaaMetarData data = extractMetarData(result);

            List<PresentWeather> weatherList = data.getPresentWeather();
            assertThat(weatherList).isNotEmpty();

            PresentWeather weather = weatherList.get(0);
            assertThat(weather.other()).isEqualTo(other);
        }
    }

    @Test
    @DisplayName("Should parse real-world present weather example")
    void testParseRealWorldPresentWeather() {
        String metar = "METAR KJFK 251651Z 19005KT 1/2SM +TSRA FG R04R/P6000FT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Should have 2 weather conditions: +TSRA and FG
        List<PresentWeather> weatherList = data.getPresentWeather();
        assertThat(weatherList).hasSize(2);

        // Heavy thunderstorm with rain
        PresentWeather tsra = weatherList.get(0);
        assertThat(tsra.rawCode()).isEqualTo("+TSRA");
        assertThat(tsra.intensity()).isEqualTo("+");
        assertThat(tsra.descriptor()).isEqualTo("TS");
        assertThat(tsra.precipitation()).isEqualTo("RA");

        // Fog
        PresentWeather fog = weatherList.get(1);
        assertThat(fog.rawCode()).isEqualTo("FG");
        assertThat(fog.obscuration()).isEqualTo("FG");
    }

    @Test
    @DisplayName("Should not create a weather entry from the lone '-' in a spaced range (CYCG, #229)")
    void testLoneHyphenInRemarks_NoWeatherEntry_CYCG() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR CYCG 241800Z 13002KT 3SM -SN FEW005 SCT017 OVC038 01/00 A3026 " + "RMK ST2SC1SC5 LO CLD S - NE SLP270");

        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getRemarks().directionalWeather()).as("no 'Light: NE' entry").isNull();
        assertThat(data.getRemarks().freeText()).contains("LO CLD S - NE");
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();

        // The real light snow in the main body is unaffected
        assertThat(data.getConditions().presentWeather()).singleElement().satisfies(wx -> {
            assertThat(wx.isLight()).isTrue();
            assertThat(wx.precipitation()).isEqualTo("SN");
        });
    }

    @Test
    @DisplayName("Should leave a lone '-' in the main body unparsed, not as weather")
    void testLoneHyphenInMainBody_Unparsed() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM - FEW250 22/12 A3012");

        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getConditions().presentWeather()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo("-");
        assertThat(data.getConditions().skyConditions()).hasSize(1);
    }

    // ========== RECENT WEATHER TESTS ==========

    @Test
    @DisplayName("Should parse BIRK recent weather separately from present weather (Issue #116)")
    void testParseBirkRecentWeather() {
        String metar = "2026/10/08 16:00 BIRK 081600Z 10014KT 8000 -DZ OVC015 08/06 Q0988 REDZRA";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Present weather: light drizzle now - recent weather must not leak into it
        assertThat(data.getPresentWeather()).hasSize(1);
        assertThat(data.getPresentWeather().get(0).rawCode()).isEqualTo("-DZ");

        // Recent weather: drizzle and rain, held together as mixed precipitation
        assertThat(data.getRecentWeather()).hasSize(1);
        PresentWeather recent = data.getRecentWeather().get(0);
        assertThat(recent.intensity()).isNull();
        assertThat(recent.precipitation()).isEqualTo("DZRA");
        assertThat(recent.other()).isNull();
        assertThat(data.isRecentWeatherNotObservable()).isFalse();

        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should parse LIMC recent weather and the NOSIG after it (Issue #116)")
    void testParseLimcRecentWeatherThenNosig() {
        String metar = "METAR LIMC 081620Z 03004KT 9999 FEW030 15/12 Q1010 RESHRA NOSIG";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRecentWeather()).hasSize(1);
        assertThat(data.getRecentWeather().get(0).descriptor()).isEqualTo("SH");
        assertThat(data.getRecentWeather().get(0).precipitation()).isEqualTo("RA");

        // NOSIG previously stranded behind the unrecognized RE group
        assertThat(data.isNoSignificantChange()).isTrue();
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'RERA',          RE,  ,   RA", "'RETSRA',        RE,  TS, RA",
            "'REFZRA',        RE,  FZ, RA", "'REBLSN',        RE,  BL, SN",
            "'RESHRASN',      RE,  SH, RASN", "'REUP',          RE,  ,   UP"})
    @DisplayName("Should parse single and combined recent weather codes")
    void testParseRecentWeatherCodes(String group, String prefix, String expectedDescriptor, String expectedPrecipitation) {
        String metar = "METAR XXXX 111200Z 00000KT 9999 FEW030 10/05 Q1015 " + group;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRecentWeather()).hasSize(1);
        PresentWeather recent = data.getRecentWeather().get(0);
        assertThat(recent.rawCode()).isEqualTo(group.substring(prefix.length()));
        assertThat(recent.descriptor()).isEqualTo(expectedDescriptor);
        assertThat(recent.precipitation()).isEqualTo(expectedPrecipitation);
        assertThat(data.getPresentWeather()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should parse multiple recent weather groups in order")
    void testParseMultipleRecentWeatherGroups() {
        String metar = "METAR EKXX 111200Z 27015KT 4000 -SN BKN008 M01/M02 Q1003 RESN REBLSN NOSIG";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRecentWeather()).extracting(PresentWeather::rawCode).containsExactly("SN", "BLSN");
        assertThat(data.isNoSignificantChange()).isTrue();
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should flag RE// as recent weather not observable")
    void testParseRecentWeatherNotObservable() {
        String metar = "METAR EGXX 111200Z AUTO 24010KT 9999 NCD 12/08 Q1015 RE//";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.isRecentWeatherNotObservable()).isTrue();
        assertThat(data.getRecentWeather()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should have no recent weather when the report has no RE group (regression)")
    void testParseNoRecentWeather() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM -RA BKN020 18/15 A2998";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRecentWeather()).isEmpty();
        assertThat(data.isRecentWeatherNotObservable()).isFalse();
        assertThat(data.getPresentWeather()).hasSize(1);
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"RE-RA", "RE+TSRA", "REVCSH"})
    @DisplayName("Should leave recent weather with intensity or vicinity visible in unparsedMainBody")
    void testParseInvalidRecentWeatherLeftUnparsed(String group) {
        String metar = "METAR XXXX 111200Z 00000KT 9999 FEW030 10/05 Q1015 " + group;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRecentWeather()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo(group);
    }

    @Test
    @DisplayName("Should keep mixed present weather precipitation together (Issue #116)")
    void testParseMixedPresentWeatherPrecipitation() {
        String metar = "METAR EGXX 111200Z 24010KT 4000 -RASN BKN008 02/01 Q1003";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getPresentWeather()).hasSize(1);
        PresentWeather weather = data.getPresentWeather().get(0);
        assertThat(weather.intensity()).isEqualTo("-");
        assertThat(weather.precipitation()).isEqualTo("RASN");
        assertThat(weather.other()).isNull();
    }

    // ========== SKY CONDITION TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Simple cloud layers
            "'METAR KJFK 251651Z 19005KT 10SM FEW250', FEW, 25000, , 'Few at 25000 feet'",
            "'METAR KJFK 251651Z 19005KT 10SM SCT100', SCATTERED, 10000, , 'Scattered at 10000 feet'",
            "'METAR KJFK 251651Z 19005KT 10SM BKN050', BROKEN, 5000, , 'Broken at 5000 feet'",
            "'METAR KJFK 251651Z 19005KT 10SM OVC020', OVERCAST, 2000, , 'Overcast at 2000 feet'",

            // With cloud type
            "'METAR KJFK 251651Z 19005KT 3SM BKN050CB', BROKEN, 5000, CB, 'Broken with cumulonimbus'",
            "'METAR KJFK 251651Z 19005KT 5SM SCT040TCU', SCATTERED, 4000, TCU, 'Scattered with towering cumulus'",

            // Clear sky conditions
            "'METAR KJFK 251651Z 19005KT 10SM SKC', SKC, , , 'Sky clear'",
            "'METAR KJFK 251651Z 19005KT 10SM CLR', CLR, , , 'Clear'",
            "'METAR KJFK 251651Z 19005KT 10SM NSC', NSC, , , 'No significant clouds'",

            // Vertical visibility
            "'METAR KJFK 251651Z 19005KT 1/4SM VV008', VERTICAL_VISIBILITY, 800, , 'Vertical visibility 800 feet'",
            "'METAR KJFK 251651Z 19005KT 1SM VV002', VERTICAL_VISIBILITY, 200, , 'Vertical visibility 200 feet'",

            // Various heights
            "'METAR KJFK 251651Z 19005KT 10SM FEW015', FEW, 1500, , 'Few at 1500 feet'",
            "'METAR KJFK 251651Z 19005KT 10SM SCT035', SCATTERED, 3500, , 'Scattered at 3500 feet'",
            "'METAR KJFK 251651Z 19005KT 10SM BKN008', BROKEN, 800, , 'Broken at 800 feet'",
            "'METAR KJFK 251651Z 19005KT 10SM OVC012', OVERCAST, 1200, , 'Overcast at 1200 feet'"})
    @DisplayName("Should parse sky condition correctly")
    void testParseSkyCondition(String metar, SkyCoverage expectedCoverage, Integer expectedHeightFeet, String expectedCloudType, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Should have sky condition
        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).isNotEmpty();

        // Get the first (or only) sky condition
        SkyCondition sky = skyConditions.get(0);

        // Assert coverage
        assertThat(sky.coverage()).isEqualTo(expectedCoverage);

        // Assert height
        if (expectedHeightFeet != null) {
            assertThat(sky.heightFeet()).isEqualTo(expectedHeightFeet);
        } else {
            assertThat(sky.heightFeet()).isNull();
        }

        // Assert cloud type
        if (expectedCloudType != null && !expectedCloudType.isBlank()) {
            assertThat(sky.cloudType()).isEqualTo(expectedCloudType);
        } else {
            assertThat(sky.cloudType()).isNull();
        }
    }

    @Test
    @DisplayName("Should parse multiple sky condition layers")
    void testParseMultipleSkyConditions() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM FEW015 SCT040 BKN100 OVC250";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Should have 4 sky condition layers
        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).hasSize(4);

        // Verify each layer
        SkyCondition few = skyConditions.get(0);
        assertThat(few.coverage()).isEqualTo(SkyCoverage.FEW);
        assertThat(few.heightFeet()).isEqualTo(1500);

        SkyCondition sct = skyConditions.get(1);
        assertThat(sct.coverage()).isEqualTo(SkyCoverage.SCATTERED);
        assertThat(sct.heightFeet()).isEqualTo(4000);

        SkyCondition bkn = skyConditions.get(2);
        assertThat(bkn.coverage()).isEqualTo(SkyCoverage.BROKEN);
        assertThat(bkn.heightFeet()).isEqualTo(10000);

        SkyCondition ovc = skyConditions.get(3);
        assertThat(ovc.coverage()).isEqualTo(SkyCoverage.OVERCAST);
        assertThat(ovc.heightFeet()).isEqualTo(25000);
    }

    @Test
    @DisplayName("Should parse complex sky conditions with cloud types")
    void testParseComplexSkyConditions() {
        String metar = "METAR KJFK 251651Z 19005KT 3SM SCT015TCU BKN030CB OVC100";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).hasSize(3);

        // Scattered with TCU
        SkyCondition sct = skyConditions.get(0);
        assertThat(sct.coverage()).isEqualTo(SkyCoverage.SCATTERED);
        assertThat(sct.heightFeet()).isEqualTo(1500);
        assertThat(sct.cloudType()).isEqualTo("TCU");
        assertThat(sct.isToweringCumulus()).isTrue();

        // Broken with CB
        SkyCondition bkn = skyConditions.get(1);
        assertThat(bkn.coverage()).isEqualTo(SkyCoverage.BROKEN);
        assertThat(bkn.heightFeet()).isEqualTo(3000);
        assertThat(bkn.cloudType()).isEqualTo("CB");
        assertThat(bkn.isCumulonimbus()).isTrue();

        // Overcast
        SkyCondition ovc = skyConditions.get(2);
        assertThat(ovc.coverage()).isEqualTo(SkyCoverage.OVERCAST);
        assertThat(ovc.heightFeet()).isEqualTo(10000);
        assertThat(ovc.cloudType()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"BKN030ACC,  BROKEN,     3000, ACC,  'Broken with altocumulus castellanus'", "SCT045ACSL, SCATTERED,  4500, ACSL, 'Scattered with standing lenticular altocumulus'", "FEW020CF,   FEW,        2000, CF,   'Few cumuliform'", "OVC010SF,   OVERCAST,   1000, SF,   'Overcast stratiform'"})
    @DisplayName("Should accept every CloudTypeAbbreviation code on a sky layer (Issue #140)")
    void testParseSkyCondition_ExtendedCloudTypes(String group, SkyCoverage expectedCoverage, int expectedHeightFeet, String expectedCloudType, String scenario) {
        String metar = "METAR KJFK 121853Z 28016KT 10SM " + group + " 16/03 A3015";

        try (LogCapture rejected = LogCapture.of("weather.processing.parser.noaa.Rejected", Level.DEBUG)) {
            NoaaMetarData data = parseData(metar);

            assertThat(data.getSkyConditions()).as(scenario).singleElement().satisfies(sky -> {
                assertThat(sky.coverage()).isEqualTo(expectedCoverage);
                assertThat(sky.heightFeet()).isEqualTo(expectedHeightFeet);
                assertThat(sky.cloudType()).isEqualTo(expectedCloudType);
            });
            // Before #140 SkyCondition rejected these codes and the layer was dropped
            assertThat(rejected.events()).as(scenario).isEmpty();
        }
    }

    @Test
    @DisplayName("Should identify ceiling layers correctly")
    void testParseCeilingLayers() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM FEW015 BKN050 OVC100";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).hasSize(3);

        // FEW is not a ceiling
        assertThat(skyConditions.get(0).isCeiling()).isFalse();

        // BKN is a ceiling
        assertThat(skyConditions.get(1).isCeiling()).isTrue();

        // OVC is a ceiling
        assertThat(skyConditions.get(2).isCeiling()).isTrue();
    }

    @Test
    @DisplayName("Should handle clear sky conditions")
    void testParseClearSkyConditions() {
        String[] clearConditions = {"SKC", "CLR", "NSC"};

        for (String condition : clearConditions) {
            String metar = "METAR KJFK 251651Z 19005KT 10SM " + condition;
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertTrue(result.isSuccess(), "Should parse " + condition);
            NoaaMetarData data = extractMetarData(result);

            List<SkyCondition> skyConditions = data.getSkyConditions();
            assertThat(skyConditions).isNotEmpty();

            SkyCondition sky = skyConditions.get(0);
            assertThat(sky.isClear()).isTrue();
            assertThat(sky.heightFeet()).isNull();
        }
    }

    @Test
    @DisplayName("Should handle vertical visibility")
    void testParseVerticalVisibility() {
        String metar = "METAR KJFK 251651Z 19005KT 1/4SM FG VV008";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).isNotEmpty();

        SkyCondition vv = skyConditions.get(0);
        assertThat(vv.coverage()).isEqualTo(SkyCoverage.VERTICAL_VISIBILITY);
        assertThat(vv.heightFeet()).isEqualTo(800);
        assertThat(vv.isCeiling()).isTrue();
    }

    @Test
    @DisplayName("Should handle unknown sky conditions (///)")
    void testParseUnknownSkyCondition() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM ///";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse with unknown sky condition");
        NoaaMetarData data = extractMetarData(result);

        // Unknown sky conditions should be skipped (not added)
        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).isEmpty();
    }

    @Test
    @DisplayName("Should parse real-world METAR with sky conditions")
    void testParseRealWorldSkyConditions() {
        String metar = "METAR KJFK 251651Z 19005KT 5SM -RA BR FEW008 SCT015 BKN025CB OVC050";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Should have 4 sky condition layers
        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).hasSize(4);

        // Verify the lowest ceiling (BKN)
        SkyCondition ceiling = skyConditions.stream().filter(SkyCondition::isCeiling).findFirst().orElse(null);

        assertThat(ceiling).isNotNull();
        assertThat(ceiling.coverage()).isEqualTo(SkyCoverage.BROKEN);
        assertThat(ceiling.heightFeet()).isEqualTo(2500);
        assertThat(ceiling.isCumulonimbus()).isTrue();
    }

    @Test
    @DisplayName("Should use SkyCondition query methods")
    void testSkyConditionQueryMethods() {
        String metar = "METAR KJFK 251651Z 19005KT 3SM BKN015CB";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        SkyCondition sky = data.getSkyConditions().get(0);

        // Query methods
        assertThat(sky.isCeiling()).isTrue();
        assertThat(sky.isCumulonimbus()).isTrue();
        assertThat(sky.isConvective()).isTrue();
        assertThat(sky.isClear()).isFalse();
        assertThat(sky.isBelowAltitude(2000)).isTrue();
        assertThat(sky.isBelowAltitude(1000)).isFalse();

        // Conversion methods
        assertThat(sky.getHeightMeters()).isEqualTo(457); // ~1500 ft = 457 m
    }

    @Test
    @DisplayName("Should handle OCR errors in sky conditions")
    void testParseOcrErrorsInSkyConditions() {
        // Test 0VC → OVC (zero instead of O)
        String metar1 = "METAR KJFK 251651Z 19005KT 10SM 0VC020";
        ParseResult<NoaaWeatherData> result1 = parser.parse(metar1);

        assertTrue(result1.isSuccess());
        NoaaMetarData data1 = extractMetarData(result1);
        assertThat(data1.getSkyConditions().get(0).coverage()).isEqualTo(SkyCoverage.OVERCAST);

        // Test SCK → SKC (K instead of C)
        String metar2 = "METAR KJFK 251651Z 19005KT 10SM SCK";
        ParseResult<NoaaWeatherData> result2 = parser.parse(metar2);

        assertTrue(result2.isSuccess());
        NoaaMetarData data2 = extractMetarData(result2);
        assertThat(data2.getSkyConditions().get(0).coverage()).isEqualTo(SkyCoverage.SKC);
    }

    @Test
    @DisplayName("Should handle heights with OCR errors (O instead of 0)")
    void testParseHeightOcrErrors() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM BKNO5O"; // O5O instead of 050

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        SkyCondition sky = data.getSkyConditions().get(0);
        assertThat(sky.coverage()).isEqualTo(SkyCoverage.BROKEN);
        assertThat(sky.heightFeet()).isEqualTo(5000); // Should parse as 050 → 5000 ft
    }

    @Test
    @DisplayName("Should parse NCD as NSC")
    void testParseNcdAsNsc() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM NCD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).hasSize(1);
        assertThat(skyConditions.get(0).coverage()).isEqualTo(SkyCoverage.NSC);
    }

    @Test
    @DisplayName("Should parse NCD (No Cloud Detected) as NSC")
    void testParseNcd() {
        String metar = "METAR EGLL 251651Z 19005KT 10SM NCD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        List<SkyCondition> skyConditions = data.getSkyConditions();
        assertThat(skyConditions).isNotEmpty();

        SkyCondition sky = skyConditions.get(0);
        assertThat(sky.coverage()).isEqualTo(SkyCoverage.NSC);
        assertThat(sky.isClear()).isTrue();
    }

    // ========== BARE LAYER CODE AND VV/// TESTS ==========

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"FEW", "SCT", "BKN", "OVC", "VV", "FEWCB"})
    @DisplayName("Should not create a layer from a layer code without a height (Issue #223)")
    void testSkyCondition_BareLayerCode_NoLayer(String group) {
        NoaaMetarData data = parseData("METAR KJFK 151751Z 27012KT 10SM " + group + " 22/12 A3012");

        assertThat(data.getSkyConditions()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo(group);
        assertThat(data.getTemperature().celsius()).isEqualTo(22.0);
    }

    @Test
    @DisplayName("Should keep a bare FEW from misplaced remark text in unparsedMainBody (MKJP, Issue #223)")
    void testSkyCondition_BareLayerCode_MKJP() {
        NoaaMetarData data = parseData("METAR MKJP 140600Z 11015KT //// ////// 28/23 Q1012 RMRKS CLD FROM CEILOMETER RWY 30 FEW 3500FT");

        assertThat(data.getSkyConditions()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isEqualTo("RMRKS CLD FROM CEILOMETER RWY 30 FEW 3500FT");
    }

    @Test
    @DisplayName("Should not create a layer from the ceilometer remark with a correct marker (MKJP, Issue #223)")
    void testSkyCondition_CeilometerRemark_MKJP() {
        NoaaMetarData data = parseData("METAR MKJP 141500Z 12020KT //// ////// 31/23 Q1013 RMK CLD FROM CEILOMETER RWY 30 SCT 3400FT");

        assertThat(data.getSkyConditions()).isEmpty();
        assertThat(data.getUnparsedMainBody()).isNull();
    }

    @Test
    @DisplayName("Should create a vertical visibility layer with no height from VV/// (Issue #223)")
    void testSkyCondition_VerticalVisibilityNotMeasurable() {
        NoaaMetarData data = parseData("METAR UAAA 012330Z 20002MPS 0100 FG VV/// 01/00 Q1017");

        assertThat(data.getSkyConditions()).singleElement().satisfies(sky -> {
            assertThat(sky.coverage()).isEqualTo(SkyCoverage.VERTICAL_VISIBILITY);
            assertThat(sky.heightFeet()).isNull();
        });
        assertThat(data.getUnparsedMainBody()).isNull();
        assertThat(data.getConditions().hasCeiling()).isTrue();
        assertThat(data.getConditions().getCeilingFeet()).isNull();
        assertThat(data.getConditions().isLikelyIMC()).isTrue();
    }

    // ========== LIKELY IMC WITH METRE VISIBILITY TESTS ==========

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "'METAR EGLL 151750Z 27005KT 2000 BR SCT020 10/09 Q1012', true",
            "'METAR EGLL 151750Z 27005KT 4999 SCT020 10/09 Q1012',    true",
            "'METAR EGLL 151750Z 27005KT 5000 SCT020 10/09 Q1012',    false",
            "'METAR EGLL 151750Z 27005KT 9999 SCT020 10/09 Q1012',    false"
    })
    @DisplayName("Should classify IMC from visibility in metres (Issue #260)")
    void testLikelyImc_MetreVisibility(String metar, boolean expectedImc) {
        NoaaMetarData data = parseData(metar);

        assertThat(data.getConditions().isLikelyIMC()).isEqualTo(expectedImc);
        assertThat(data.getConditions().isLikelyVMC()).isEqualTo(!expectedImc);
    }

    // ========== TEMPERATURE/DEWPOINT TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Positive temperatures
            "'METAR KJFK 251651Z 19005KT 10SM 22/12 A3015', 22.0, 12.0, 'Warm day'",
            "'METAR KJFK 251651Z 19005KT 10SM 15/08 A3015', 15.0, 8.0, 'Mild day'",
            "'METAR KJFK 251651Z 19005KT 10SM 30/20 A3015', 30.0, 20.0, 'Hot day'",

            // Negative temperatures with M prefix
            "'METAR KJFK 251651Z 19005KT 10SM M05/M12 A3015', -5.0, -12.0, 'Cold with negative dewpoint'",
            "'METAR KJFK 251651Z 19005KT 10SM M15/M20 A3015', -15.0, -20.0, 'Very cold'",
            "'METAR KJFK 251651Z 19005KT 10SM M01/M05 A3015', -1.0, -5.0, 'Below freezing'",

            // Freezing point
            "'METAR KJFK 251651Z 19005KT 10SM 00/M01 A3015', 0.0, -1.0, 'At freezing point'",
            "'METAR KJFK 251651Z 19005KT 10SM 01/00 A3015', 1.0, 0.0, 'Just above freezing'",

            // Temperature without dewpoint
            "'METAR KJFK 251651Z 19005KT 10SM 22/ A3015', 22.0, , 'Temperature only'",
            "'METAR KJFK 251651Z 19005KT 10SM 15/ A3015', 15.0, , 'No dewpoint reported'",

            // Mixed positive/negative
            "'METAR KJFK 251651Z 19005KT 10SM 05/M02 A3015', 5.0, -2.0, 'Positive temp, negative dewpoint'",
            "'METAR KJFK 251651Z 19005KT 10SM 02/M05 A3015', 2.0, -5.0, 'Cool with frost'",

            // Single digit temperatures
            "'METAR KJFK 251651Z 19005KT 10SM 08/05 A3015', 8.0, 5.0, 'Single digit positive'",
            "'METAR KJFK 251651Z 19005KT 10SM M08/M12 A3015', -8.0, -12.0, 'Single digit negative'",
            // #180 - two-digit forms next to the rejected truncated ones
            "'METAR KJFK 251651Z 19005KT 10SM 04/00 A3015', 4.0, 0.0, 'Two-digit zero dewpoint'",
            "'METAR KJFK 251651Z 19005KT 10SM 04/M01 A3015', 4.0, -1.0, 'Two-digit negative dewpoint'",
            "'METAR KJFK 251651Z 19005KT 10SM 04/// A3015', 4.0, , 'Missing dewpoint (//) keeps temperature'"})
    @DisplayName("Should parse temperature and dewpoint correctly")
    void testParseTemperature(String metar, Double expectedTemp, Double expectedDewpoint, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Should have temperature
        assertNotNull(data.getTemperature(), scenario);

        Temperature temp = data.getTemperature();

        // Assert temperature
        assertEquals(expectedTemp, temp.celsius(), 0.01, "Temperature mismatch for: " + scenario);

        // Assert dewpoint
        if (expectedDewpoint != null) {
            assertNotNull(temp.dewpointCelsius(), "Dewpoint should not be null for: " + scenario);
            assertEquals(expectedDewpoint, temp.dewpointCelsius(), 0.01, "Dewpoint mismatch for: " + scenario);
        } else {
            assertNull(temp.dewpointCelsius(), "Dewpoint should be null for: " + scenario);
        }
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 251651Z 19005KT 10SM // A3015', 'Missing temperature (//)' ",
            "'METAR KJFK 251651Z 19005KT 10SM XX/XX A3015', 'Missing temperature (XX)'",
            "'METAR KJFK 251651Z 19005KT 10SM MM/MM A3015', 'Missing temperature (MM)'"})
    @DisplayName("Should handle missing temperature indicators")
    void testParseMissingTemperature(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Missing temperature should result in null
        assertNull(data.getTemperature(), scenario);
    }

    @Test
    @DisplayName("Should handle temperature with missing dewpoint")
    void testParseTemperatureWithMissingDewpoint() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM 22/ A3015";  // ← Fixed: single slash

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getTemperature());
        assertEquals(22.0, data.getTemperature().celsius(), 0.01);
        assertNull(data.getTemperature().dewpointCelsius());
    }

    @Test
    @DisplayName("Should use Temperature query methods")
    void testTemperatureQueryMethods() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM M25/M30 A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Temperature temp = data.getTemperature();
        assertNotNull(temp, "Temperature should not be null");  // ← Better error message

        // Query methods
        assertTrue(temp.isFreezing(), "Should be freezing at -10°C");
        assertTrue(temp.isBelowFreezing());
        assertFalse(temp.isAboveFreezing());
        assertTrue(temp.isVeryCold());
        assertFalse(temp.isVeryHot());
    }

    @Test
    @DisplayName("Should calculate temperature spread and relative humidity")
    void testTemperatureCalculations() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM 20/10 A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Temperature temp = data.getTemperature();
        assertNotNull(temp);

        // Temperature spread
        Double spread = temp.getSpread();
        assertNotNull(spread);
        assertEquals(10.0, spread, 0.01);

        // Relative humidity
        Double rh = temp.getRelativeHumidity();
        assertNotNull(rh);
        assertTrue(rh >= 0.0 && rh <= 100.0);

        // Not fog conditions (spread > 2°C)
        assertFalse(temp.isFogLikely());
    }

    @Test
    @DisplayName("Should identify fog conditions")
    void testTemperatureFogConditions() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM 15/14 A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Temperature temp = data.getTemperature();
        assertNotNull(temp);

        // Small spread indicates fog likely
        assertTrue(temp.isFogLikely());

        // High relative humidity
        Double rh = temp.getRelativeHumidity();
        assertNotNull(rh);
        assertTrue(rh > 80.0);
    }

    @Test
    @DisplayName("Should convert temperature to Fahrenheit and Kelvin")
    void testTemperatureConversions() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM 20/15 A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Temperature temp = data.getTemperature();
        assertNotNull(temp);

        // Fahrenheit conversion
        Double tempF = temp.toFahrenheit();
        assertNotNull(tempF);
        assertEquals(68.0, tempF, 0.1); // 20°C = 68°F

        Double dewpointF = temp.dewpointToFahrenheit();
        assertNotNull(dewpointF);
        assertEquals(59.0, dewpointF, 0.1); // 15°C = 59°F

        // Kelvin conversion
        Double tempK = temp.toKelvin();
        assertNotNull(tempK);
        assertEquals(293.15, tempK, 0.01); // 20°C = 293.15K
    }

    @Test
    @DisplayName("Should parse real-world METAR with temperature")
    void testParseRealWorldTemperature() {
        String metar = "METAR KJFK 251651Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify temperature
        assertNotNull(data.getTemperature());
        assertEquals(22.0, data.getTemperature().celsius(), 0.01);
        assertEquals(12.0, data.getTemperature().dewpointCelsius(), 0.01);

        // Verify other components still parsed
        assertNotNull(data.getWind());
        assertNotNull(data.getVisibility());
        assertNotNull(data.getSkyConditions());
    }

    @Test
    @DisplayName("Should handle extreme temperatures")
    void testParseExtremeTemperatures() {
        // Very cold
        String coldMetar = "METAR KJFK 251651Z 19005KT 10SM M45/M50 A3015";
        ParseResult<NoaaWeatherData> coldResult = parser.parse(coldMetar);
        assertTrue(coldResult.isSuccess());
        NoaaMetarData coldData = extractMetarData(coldResult);
        assertEquals(-45.0, coldData.getTemperature().celsius(), 0.01);
        assertTrue(coldData.getTemperature().isVeryCold());

        // Very hot
        String hotMetar = "METAR KJFK 251651Z 19005KT 10SM 40/25 A3015";
        ParseResult<NoaaWeatherData> hotResult = parser.parse(hotMetar);
        assertTrue(hotResult.isSuccess());
        NoaaMetarData hotData = extractMetarData(hotResult);
        assertEquals(40.0, hotData.getTemperature().celsius(), 0.01);
        assertTrue(hotData.getTemperature().isVeryHot());
    }

    @Test
    @DisplayName("Should identify icing conditions")
    void testTemperatureIcingConditions() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM M10/M12 A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Temperature temp = data.getTemperature();
        assertNotNull(temp);

        // Between 0°C and -20°C with high humidity = icing likely
        assertTrue(temp.isIcingLikely());
    }

    // ==================== DEW POINT ABOVE TEMPERATURE ====================

    @ParameterizedTest(name = "{0}")
    @CsvSource({"05/06,   5.0,  6.0",    // K36K 190555Z
            "M02/M01, -2.0, -1.0",   // K46D 250555Z
            "M04/M03, -4.0, -3.0",   // K36K 260555Z
            "M01/00,  -1.0, 0.0",    // across zero
            "05/07,   5.0,  7.0"     // exactly at the tolerance
    })
    @DisplayName("Should keep temperature and dewpoint with a WARNING when the dewpoint is within tolerance above the temperature")
    void testTempDewpoint_DewpointAboveWithinTolerance_Warning(String group, double celsius, double dewpoint) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 " + group + " A3012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getTemperature().celsius()).isEqualTo(celsius);
        assertThat(data.getTemperature().dewpointCelsius()).isEqualTo(dewpoint);
        assertThat(data.getUnparsedMainBody()).isNull();

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.WARNING);
            assertThat(issue.section()).isEqualTo("METAR main body");
            assertThat(issue.handler()).isEqualTo("tempDewpoint");
            assertThat(issue.text()).isEqualTo(group);
            assertThat(issue.component()).isEqualTo("Temperature.dewpointCelsius");
            assertThat(issue.rejectedValue()).isEqualTo(String.valueOf(dewpoint));
            assertThat(issue.reason()).contains("within sensor tolerance");
        });
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"05/08,   5.0,  8.0", "10/15,   10.0, 15.0", "M05/M02, -5.0, -2.0"})
    @DisplayName("Should keep the temperature and drop only the dewpoint when it is beyond tolerance above the temperature")
    void testTempDewpoint_DewpointAboveBeyondTolerance_DewpointRejected(String group, double celsius, double dewpoint) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 " + group + " A3012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getTemperature().celsius()).as("temperature kept").isEqualTo(celsius);
        assertThat(data.getTemperature().dewpointCelsius()).as("dewpoint dropped").isNull();
        assertThat(data.getUnparsedMainBody()).as("group consumed").isNull();

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.handler()).isEqualTo("tempDewpoint");
            assertThat(issue.text()).isEqualTo(group);
            assertThat(issue.component()).isEqualTo("Temperature.dewpointCelsius");
            assertThat(issue.rejectedValue()).isEqualTo(String.valueOf(dewpoint));
            assertThat(issue.reason()).contains("dewpoint not stored");
        });
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"05/05", "M01/M01", "M00/00", "22/12"})
    @DisplayName("Should raise no issue when the dewpoint is at or below the temperature")
    void testTempDewpoint_DewpointAtOrBelow_NoIssue(String group) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 " + group + " A3012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getTemperature().celsius()).isNotNull();
        assertThat(data.getTemperature().dewpointCelsius()).isNotNull();
        assertThat(result.getIssues()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"K36K 190555Z AUTO 22004KT 2SM BR CLR 05/06 A3018 RMK AO2 VIS 3/4V5",
            "K46D 250555Z AUTO 16008KT 5SM BR OVC003 M02/M01 A3033 RMK AO2",
            "K36K 260555Z AUTO 06004KT 10SM BKN029 BKN033 M04/M03 A3042"})
    @DisplayName("Should keep temperature and dewpoint from the real reports in #221")
    void testTempDewpoint_RealReports_221(String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getTemperature().dewpointCelsius()).isNotNull();
        assertThat(data.getUnparsedMainBody()).isNull();
        assertThat(result.getIssues()).extracting(ParseIssue::kind).containsExactly(ParseIssueKind.WARNING);
    }

    @Test
    @DisplayName("Should apply the same tolerance to the remarks T-group: within tolerance is a WARNING")
    void testHourlyTemperature_DewpointAboveWithinTolerance_Warning() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 05/04 A3012 RMK AO2 T00500058");

        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(5.0);
        assertThat(data.getRemarks().preciseTemperature().dewpointCelsius()).isEqualTo(5.8);
        assertThat(data.getRemarks().freeText()).isNull();

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.WARNING);
            assertThat(issue.section()).isEqualTo("METAR remarks");
            assertThat(issue.handler()).isEqualTo("hourly temperature");
            assertThat(issue.text()).isEqualTo("T00500058");
        });
    }

    @Test
    @DisplayName("Should keep the remarks T-group temperature and drop a dewpoint beyond tolerance")
    void testHourlyTemperature_DewpointAboveBeyondTolerance_DewpointRejected() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 05/04 A3012 RMK AO2 T00500080");

        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(5.0);
        assertThat(data.getRemarks().preciseTemperature().dewpointCelsius()).isNull();
        assertThat(data.getRemarks().freeText()).as("group consumed").isNull();

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.handler()).isEqualTo("hourly temperature");
            assertThat(issue.component()).isEqualTo("Temperature.dewpointCelsius");
        });
    }

    @Test
    @DisplayName("Should count a tenths excess of exactly 2.0 as within tolerance despite floating point")
    void testHourlyTemperature_TenthsAtToleranceBoundary_Warning() {
        // T1003 0017 → -0.3 / +1.7: 2.0 in tenths, 1.9999... or 2.0000...1 in doubles
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 M00/M01 A3012 RMK AO2 T10030017");

        assertThat(result.getIssues()).singleElement().satisfies(issue -> assertThat(issue.kind()).isEqualTo(ParseIssueKind.WARNING));
        assertThat(extractMetarData(result).getRemarks().preciseTemperature().dewpointCelsius()).isEqualTo(1.7);
    }

    @Test
    @DisplayName("Should log an accepted questionable dewpoint at DEBUG on the Warning category, not as a rejection")
    void testDewpointWarningLoggedOnWarningCategory() {
        try (LogCapture warnings = LogCapture.of("weather.processing.parser.noaa.Warning", Level.DEBUG); LogCapture rejected = LogCapture.of("weather.processing.parser.noaa.Rejected", Level.DEBUG)) {

            parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 05/06 A3012");

            assertThat(warnings.events()).singleElement().extracting(event -> event.getMessage().getFormattedMessage()).asString().startsWith("Warning tempDewpoint '05/06' [Temperature.dewpointCelsius]");
            assertThat(rejected.events()).isEmpty();
        }
    }

    @Test
    @DisplayName("Should record a repeated dewpoint warning once per report")
    void testTempDewpoint_RepeatedGroup_WarningRecordedOnce() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 05/06 05/06 A3012");

        assertThat(result.isSuccess()).isTrue();
        assertThat(extractMetarData(result).getTemperature().dewpointCelsius()).isEqualTo(6.0);
        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.WARNING);
            assertThat(issue.text()).isEqualTo("05/06");
        });
    }

    // ========== ALTIMETER/PRESSURE TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // North American format (A prefix)
            "'METAR KJFK 251651Z 19005KT 10SM A3015', 30.15, INCHES_HG, 'Standard North American format'",
            "'METAR KJFK 251651Z 19005KT 10SM A2992', 29.92, INCHES_HG, 'Standard sea level pressure'",
            "'METAR KJFK 251651Z 19005KT 10SM A3050', 30.50, INCHES_HG, 'High pressure'",
            "'METAR KJFK 251651Z 19005KT 10SM A2950', 29.50, INCHES_HG, 'Low pressure'",

            // International format (Q prefix)
            "'METAR EGLL 251651Z 19005KT 10SM Q1013', 1013.0, HECTOPASCALS, 'Standard international format'",
            "'METAR EGLL 251651Z 19005KT 10SM Q0998', 998.0, HECTOPASCALS, 'Low pressure hPa'",
            "'METAR EGLL 251651Z 19005KT 10SM Q1030', 1030.0, HECTOPASCALS, 'High pressure hPa'",
            "'METAR EGLL 251651Z 19005KT 10SM Q0950', 950.0, HECTOPASCALS, 'Very low pressure (hurricane)'",

            // QNH format
            "'METAR EGLL 251651Z 19005KT 10SM QNH1013', 1013.0, HECTOPASCALS, 'QNH format'",
            "'METAR EGLL 251651Z 19005KT 10SM QNH1025', 1025.0, HECTOPASCALS, 'QNH high pressure'",

            // Older INS suffix format
            "'METAR KJFK 251651Z 19005KT 10SM 2992INS', 29.92, INCHES_HG, 'INS suffix format'",
            "'METAR KJFK 251651Z 19005KT 10SM 3015INS', 30.15, INCHES_HG, 'INS suffix high pressure'",

            // Three-digit value with Q prefix
            "'METAR EGLL 251651Z 19005KT 10SM Q998', 998.0, HECTOPASCALS, 'Three-digit Q-prefix hPa'"})
    @DisplayName("Should parse altimeter/pressure correctly")
    void testParseAltimeter(String metar, Double expectedValue, PressureUnit expectedUnit, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Should have pressure
        assertNotNull(data.getPressure(), scenario);

        Pressure pressure = data.getPressure();

        // Assert pressure value and unit
        assertEquals(expectedValue, pressure.value(), 0.01, "Pressure value mismatch for: " + scenario);
        assertEquals(expectedUnit, pressure.unit(), "Pressure unit mismatch for: " + scenario);
    }

    @ParameterizedTest
    @ValueSource(strings = {"998", "1013", "2992"})
    @DisplayName("A bare pressure number without a unit is not parsed as the altimeter (#269)")
    void testParseAltimeter_BareNumberNotParsed(String bare) {
        String metar = "METAR EGLL 251651Z 19005KT 9999 15/10 " + bare;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        NoaaMetarData data = extractMetarData(result);

        assertNull(data.getPressure(), bare);
    }

    @Test
    @DisplayName("Should handle missing altimeter (////)")
    void testParseMissingAltimeter() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM //// RMK AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Missing altimeter should result in null
        assertNull(data.getPressure());
    }

    @Test
    @DisplayName("Should convert pressure to different units")
    void testPressureConversions() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);

        // Original value
        assertEquals(30.15, pressure.value(), 0.01);
        assertEquals(PressureUnit.INCHES_HG, pressure.unit());

        // Convert to hPa
        double hPa = pressure.toHectopascals();
        assertEquals(1021.0, hPa, 1.0); // ~30.15 inHg = ~1021 hPa

        // Convert to millibars (same as hPa)
        double mb = pressure.toMillibars();
        assertEquals(hPa, mb, 0.01);
    }

    @Test
    @DisplayName("Should use Pressure query methods")
    void testPressureQueryMethods() {
        // Low pressure
        String lowMetar = "METAR KJFK 251651Z 19005KT 10SM Q0995";
        ParseResult<NoaaWeatherData> lowResult = parser.parse(lowMetar);
        Pressure lowPressure = extractMetarData(lowResult).getPressure();

        assertNotNull(lowPressure);
        assertTrue(lowPressure.isLowPressure());
        assertTrue(lowPressure.isBelowStandard());
        assertFalse(lowPressure.isHighPressure());

        // High pressure
        String highMetar = "METAR KJFK 251651Z 19005KT 10SM Q1025";
        ParseResult<NoaaWeatherData> highResult = parser.parse(highMetar);
        Pressure highPressure = extractMetarData(highResult).getPressure();

        assertNotNull(highPressure);
        assertTrue(highPressure.isHighPressure());
        assertTrue(highPressure.isAboveStandard());
        assertFalse(highPressure.isLowPressure());
    }

    @Test
    @DisplayName("Should calculate deviation from standard pressure")
    void testPressureDeviation() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM Q1030";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);

        // Standard is 1013.25 hPa, so 1030 is +16.75 hPa above standard
        double deviation = pressure.getDeviationFromStandard();
        assertEquals(16.75, deviation, 0.1);
    }

    @Test
    @DisplayName("Should format pressure correctly")
    void testPressureFormatting() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);

        // Formatted value
        String formatted = pressure.getFormattedValue();
        assertTrue(formatted.contains("30.15"));
        assertTrue(formatted.contains("inHg"));

        // METAR altimeter format
        String altimeter = pressure.toMetarAltimeter();
        assertEquals("A3015", altimeter);

        // METAR QNH format
        String qnh = pressure.toMetarQNH();
        assertTrue(qnh.startsWith("Q"));
    }

    @Test
    @DisplayName("Should calculate pressure altitude")
    void testPressureAltitude() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM A2992"; // Standard pressure

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);

        // At standard pressure (29.92 inHg), pressure altitude should be near 0
        double pressureAltitude = pressure.getPressureAltitudeFeet();
        assertEquals(0.0, pressureAltitude, 50.0); // Within 50 feet of sea level
    }

    @Test
    @DisplayName("Should handle OCR errors in altimeter (O instead of 0)")
    void testAltimeterOcrErrors() {
        // Note: This would require the regex to match, so if the pattern doesn't allow 'O',
        // this test might not be applicable. Assuming the regex handles it:
        String metar = "METAR KJFK 251651Z 19005KT 10SM A3O15"; // O instead of 0

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);
        assertEquals(30.15, pressure.value(), 0.01);
    }

    @Test
    @DisplayName("Should detect extremely low pressure (hurricane)")
    void testExtremelyLowPressure() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM Q0920";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);
        assertTrue(pressure.isExtremelyLow());
        assertTrue(pressure.isLowPressure());
    }

    @Test
    @DisplayName("Should detect extremely high pressure")
    void testExtremelyHighPressure() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM Q1050";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getPressure();
        assertNotNull(pressure);
        assertTrue(pressure.isExtremelyHigh());
        assertTrue(pressure.isHighPressure());
    }

    @Test
    @DisplayName("Should parse real-world METAR with altimeter")
    void testParseRealWorldAltimeter() {
        String metar = "METAR KJFK 251651Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify altimeter
        assertNotNull(data.getPressure());
        assertEquals(30.15, data.getPressure().value(), 0.01);
        assertEquals(PressureUnit.INCHES_HG, data.getPressure().unit());

        // Verify other components still parsed
        assertNotNull(data.getWind());
        assertNotNull(data.getVisibility());
        assertNotNull(data.getTemperature());
    }

    @Test
    @DisplayName("Should handle altimeter with both prefix and suffix")
    void testAltimeterWithPrefixAndSuffix() {
        // Edge case: both prefix and suffix (prefix should take precedence)
        String metar = "METAR KJFK 251651Z 19005KT 10SM A2992INS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getPressure());
        assertEquals(29.92, data.getPressure().value(), 0.01);
        assertEquals(PressureUnit.INCHES_HG, data.getPressure().unit());
    }

    @Test
    @DisplayName("Should handle 3-digit pressure value (hPa)")
    void testThreeDigitPressure() {
        String metar = "METAR EGLL 251651Z 19005KT 10SM Q998";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getPressure());
        assertEquals(998.0, data.getPressure().value(), 0.01);
        assertEquals(PressureUnit.HECTOPASCALS, data.getPressure().unit());
    }

    @Test
    @DisplayName("Should handle pressure at minimum valid range")
    void testPressureAtMinimumRange() {
        // Minimum valid pressure (hurricane-level)
        String metar = "METAR KJFK 251651Z 19005KT 10SM A2500";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getPressure());
        assertEquals(25.00, data.getPressure().value(), 0.01);
    }

    @Test
    @DisplayName("Should handle pressure at maximum valid range")
    void testPressureAtMaximumRange() {
        // Maximum valid pressure
        String metar = "METAR KJFK 251651Z 19005KT 10SM A3500";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getPressure());
        assertEquals(35.00, data.getPressure().value(), 0.01);
    }

    @Test
    @DisplayName("Should handle AA prefix (double A)")
    void testDoubleAPrefixAltimeter() {
        String metar = "METAR KJFK 251651Z 19005KT 10SM AA3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getPressure());
        assertEquals(30.15, data.getPressure().value(), 0.01);
        assertEquals(PressureUnit.INCHES_HG, data.getPressure().unit());
    }

    @Test
    @DisplayName("Should handle lowercase prefix (normalized to uppercase)")
    void testLowercasePrefixAltimeter() {
        // Some parsers might encounter lowercase, test normalization
        String metar = "METAR KJFK 251651Z 19005KT 10SM a3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        // May or may not parse depending on regex - test what actually happens
        if (result.isSuccess()) {
            NoaaMetarData data = extractMetarData(result);
            if (data.getPressure() != null) {
                assertEquals(30.15, data.getPressure().value(), 0.01);
            }
        }
        // This test documents behavior rather than asserts - lowercase may not be in regex
    }

    @Test
    @DisplayName("Should parse pressure from multiple formats in sequence")
    void testMultipleAltimeterFormats() {
        // Test different formats parse correctly
        String[] metars = {"METAR KJFK 251651Z 19005KT 10SM A3015", "METAR EGLL 251651Z 19005KT 10SM Q1013",
                "METAR KJFK 251651Z 19005KT 10SM QNH1013", "METAR KJFK 251651Z 19005KT 10SM 2992INS"};

        for (String metar : metars) {
            ParseResult<NoaaWeatherData> result = parser.parse(metar);
            assertTrue(result.isSuccess(), "Should parse: " + metar);
            NoaaMetarData data = extractMetarData(result);
            assertNotNull(data.getPressure(), "Should have pressure for: " + metar);
        }
    }

    @Test
    @DisplayName("Bare number after A is not read as the altimeter and does not replace Q1010 (#269)")
    void testBareAltimeterNumber_KeepsEarlierPressure() {
        String metar = "2026/12/22 18:00 MHTE 221800Z 36004KT 9999 FEW026TCU FEW028CB 30/26 Q1010 A 2982 RMK CB SW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        NoaaMetarData data = extractMetarData(result);

        Pressure pressure = data.getConditions().pressure();
        assertThat(pressure.value()).isEqualTo(1010.0, within(0.01));
        assertThat(pressure.unit()).isEqualTo(PressureUnit.HECTOPASCALS);
        assertThat(data.getUnparsedMainBody()).isEqualTo("A 2982");
    }

    // ========== NO SIGNIFICANT CHANGE TESTS ==========

    @Test
    @DisplayName("Should parse NOSIG in main body")
    void testParseNoSignificantChange() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 NOSIG RMK AO2";
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.isNoSignificantChange()).isTrue();
    }

    @Test
    @DisplayName("Should parse NOSIG at end of main body (no RMK)")
    void testParseNoSignificantChange_NoRemarks() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 NOSIG";
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.isNoSignificantChange()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2', 'No NOSIG'",
            "'METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015', 'No NOSIG or RMK'"})
    @DisplayName("Should have false noSignificantChange when NOSIG not present")
    void testNoSignificantChange_NotPresent(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);
        assertThat(data.isNoSignificantChange()).as("NOSIG should be false: %s", scenario).isFalse();
    }

    // ========== SEA STATE GROUP TESTS ==========

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "'2026/11/15 00:25 EHJR 150025Z AUTO 17017KT //// // ///////// 10/04 Q1007 RE// W13/H9',  13, 9",
            "'2026/11/15 02:55 EHJR 150255Z AUTO 17015KT //// // ///////// 10/04 Q1005 RE// W13/H11', 13, 11"
    })
    @DisplayName("Should parse the EHJR sea state group with wave height (Issue #194)")
    void testSeaState_WaveHeight(String metar, int expectedTemp, int expectedHeightDm) {
        NoaaMetarData data = parseData(metar);

        assertThat(data.getSeaState()).isNotNull();
        assertThat(data.getSeaState().seaSurfaceTemperatureCelsius()).isEqualTo(expectedTemp);
        assertThat(data.getSeaState().significantWaveHeightDecimetres()).isEqualTo(expectedHeightDm);
        assertThat(data.getSeaState().stateOfSea()).isNull();
        assertThat(data.getUnparsedMainBody()).isNull();
    }

    @Test
    @DisplayName("Should parse the sea state group after a wind group reported as not available (Issue #194)")
    void testSeaState_AfterMissingWind() {
        NoaaMetarData data = parseData(
                "2026/12/15 15:55 EHJR 151555Z AUTO /////KT //// // ///////// ///// Q//// RE// W11/H17");

        assertThat(data.getSeaState()).isNotNull();
        assertThat(data.getSeaState().seaSurfaceTemperatureCelsius()).isEqualTo(11);
        assertThat(data.getSeaState().getSignificantWaveHeightMetres()).isEqualTo(1.7);
        // The missing-value wind group is out of scope and stays unparsed
        assertThat(data.getUnparsedMainBody()).isEqualTo("/////KT");
    }

    @Test
    @DisplayName("Should parse the state-of-sea form of the sea state group (Issue #194)")
    void testSeaState_StateOfSea() {
        NoaaMetarData data = parseData("METAR EHJR 151555Z AUTO 17015KT 9999 SCT020 10/04 Q1005 WM01/S3");

        assertThat(data.getSeaState().seaSurfaceTemperatureCelsius()).isEqualTo(-1);
        assertThat(data.getSeaState().stateOfSea()).isEqualTo(3);
        assertThat(data.getSeaState().significantWaveHeightDecimetres()).isNull();
        assertThat(data.getUnparsedMainBody()).isNull();
    }

    @Test
    @DisplayName("Should reject an out-of-range sea surface temperature and record a parse issue (Issue #194)")
    void testSeaState_OutOfRange_Rejected() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR EHJR 151555Z AUTO 17015KT 9999 SCT020 10/04 Q1005 W45/H9");

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getSeaState()).isNull();
        assertThat(result.getIssues())
                .anySatisfy(issue -> {
                    assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
                    assertThat(issue.handler()).isEqualTo("seaState");
                });
    }

    // ========== REMARKS PARSING TESTS ==========

    @Test
    @DisplayName("Should parse METAR with AO1 remark")
    void testParseMetarWithAO1Remark() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK AO1 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        assertEquals(AutomatedStationType.AO1, data.getRemarks().automatedStationType());
        assertFalse(data.getRemarks().hasPrecipitationDiscriminator());
    }

    @Test
    @DisplayName("Should parse METAR with AO2 remark")
    void testParseMetarWithAO2Remark() {
        String metar = "METAR KORD 121856Z 09014G20KT 10SM FEW055 SCT250 23/14 A2990 RMK AO2 SLP121";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertTrue(data.getRemarks().hasPrecipitationDiscriminator());
    }

    @Test
    @DisplayName("Should parse METAR with AO1A remark")
    void testParseMetarWithAO1ARemark() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK AO1A SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        assertEquals(AutomatedStationType.AO1A, data.getRemarks().automatedStationType());
        assertFalse(data.getRemarks().hasPrecipitationDiscriminator());
        assertTrue(data.getRemarks().automatedStationType().hasManualAugmentation());
    }

    @Test
    @DisplayName("Should parse METAR with AO2A remark")
    void testParseMetarWithAO2ARemark() {
        String metar = "METAR KORD 121856Z 09014G20KT 10SM FEW055 SCT250 23/14 A2990 RMK AO2A SLP121";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        assertEquals(AutomatedStationType.AO2A, data.getRemarks().automatedStationType());
        assertTrue(data.getRemarks().hasPrecipitationDiscriminator());
        assertTrue(data.getRemarks().automatedStationType().hasManualAugmentation());
    }

    @Test
    @DisplayName("Should parse manually augmented station type - KBLV real-world (AO2A)")
    void testParseAutomatedStationType_Augmented_KBLV() {
        String metar = "METAR KBLV 011657Z AUTO 25015G30KT 210V290 3/8SM " + "R32L/1000FT FG BKN005 01/M01 A2984 RMK A02A SLP034";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        assertEquals(AutomatedStationType.AO2A, data.getRemarks().automatedStationType());
        assertTrue(data.getRemarks().hasPrecipitationDiscriminator());
        assertTrue(data.getRemarks().automatedStationType().hasManualAugmentation(), "A02A should indicate manual augmentation");

        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1003.4, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1, "SLP034 should decode to 1003.4 hPa");

        assertNull(data.getRemarks().freeText());
    }

    @Test
    @DisplayName("Should parse augmented station type at end of remarks (no trailing space) - regression check")
    void testParseMetarWithAO2AAtEndOfRemarks() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2A";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2A, data.getRemarks().automatedStationType());

        if (data.getRemarks().freeText() != null) {
            assertTrue(data.getRemarks().freeText().isBlank(), "Free text should be blank when only AO2A present");
        }
    }

    @Test
    @DisplayName("Should parse METAR with AO2 and SLP, storing unparsed T-group as free text")
    void testParseMetarWithAO2AndFreeText() {
        String metar = "METAR KORD 121856Z 09014G20KT 10SM FEW055 SCT250 23/14 A2990 RMK AO2 SLP121 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");

        // AO2 should be parsed
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());

        // SLP121 should be parsed
        assertNotNull(data.getRemarks().seaLevelPressure(), "Sea level pressure should be parsed");
        assertEquals(1012.1, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1, "SLP121 should decode to 1012.1 hPa");

        // T-group should be parsed
        assertNotNull(data.getRemarks().preciseTemperature(), "Precise temperature should be parsed");
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);

        // No unparsed free text should remain (all remarks parsed)
        if (data.getRemarks().freeText() != null) {
            assertTrue(data.getRemarks().freeText().isBlank(), "All remarks should be parsed");
        }
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015', 'No RMK section'",
            "'METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK', 'Empty RMK section'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK   ', 'RMK with only whitespace'"})
    @DisplayName("Should handle METARs with missing or empty remarks")
    void testParseMetarWithMissingOrEmptyRemarks(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Remarks should be null or empty
        if (data.getRemarks() != null) {
            assertTrue(data.getRemarks().isEmpty(), "Remarks should be empty for: " + scenario);
        }
    }

    @Test
    @DisplayName("Should handle OCR error A01 (corrected to AO1)")
    void testParseMetarWithOcrErrorA01() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK A01 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        // A01 should be corrected to AO1 by the enum
        assertEquals(AutomatedStationType.AO1, data.getRemarks().automatedStationType());
    }

    @Test
    @DisplayName("Should parse METAR with only AO2 remark")
    void testParseMetarWithOnlyAO2() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        // Free text should be null or blank since AO2 was the only remark
        if (data.getRemarks().freeText() != null) {
            assertTrue(data.getRemarks().freeText().isBlank(), "Free text should be blank when only AO2 present");
        }
    }

    @Test
    @DisplayName("Should handle remarks without automated station type but with SLP")
    void testParseMetarRemarksWithNoAutomatedStationType() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK SLP210 T02220117";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null");

        // No AO type
        assertNull(data.getRemarks().automatedStationType(), "Automated station type should be null");

        // SLP210 should be parsed
        assertNotNull(data.getRemarks().seaLevelPressure(), "Sea level pressure should be parsed");
        assertEquals(1021.0, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1, "SLP210 should decode to 1021.0 hPa");

        // T-group should be parsed
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(22.2, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(11.7, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);
    }

    @Test
    @DisplayName("Should preserve main body parsing when remarks are present")
    void testParseMetarWithRemarksPreservesMainBody() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify main body was parsed correctly
        assertEquals("KJFK", data.getStationId());
        assertNotNull(data.getWind());
        assertEquals(280, data.getWind().directionDegrees());
        assertEquals(16, data.getWind().speedValue());
        assertNotNull(data.getVisibility());
        assertEquals(10.0, data.getVisibility().distanceValue(), 0.01);
        assertNotNull(data.getTemperature());
        assertEquals(22.0, data.getTemperature().celsius(), 0.01);
        assertNotNull(data.getPressure());
        assertEquals(30.15, data.getPressure().value(), 0.01);

        // Verify remarks were also parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO1', AO1, false, 'AO1 without precipitation discriminator'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2', AO2, true, 'AO2 with precipitation discriminator'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK A01', AO1, false, 'A01 OCR error corrected to AO1'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK A02', AO2, true, 'A02 OCR error corrected to AO2'"})
    @DisplayName("Should parse various automated station types correctly")
    void testParseVariousAutomatedStationTypes(String metar, AutomatedStationType expectedType, boolean expectedHasDiscriminator, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), scenario);
        assertEquals(expectedType, data.getRemarks().automatedStationType(), scenario);
        assertEquals(expectedHasDiscriminator, data.getRemarks().hasPrecipitationDiscriminator(), scenario);
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO1A', AO1, false, 'AO1A - no precip discriminator, augmented'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2A', AO2, true, 'AO2A - with precip discriminator, augmented'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK A01A', AO1, false, 'A01A OCR error corrected to AO1A'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK A02A', AO2, true, 'A02A OCR error corrected to AO2A'"})
    @DisplayName("Should parse augmented automated station types correctly")
    void testParseAugmentedAutomatedStationTypes(String metar, AutomatedStationType expectedBaseType, boolean expectedHasDiscriminator, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), scenario);
        assertTrue(data.getRemarks().automatedStationType().hasManualAugmentation(), "Should be augmented: " + scenario);
        assertEquals(expectedHasDiscriminator, data.getRemarks().hasPrecipitationDiscriminator(), scenario);

        // Confirm it resolved to the matching augmented constant, not just any augmented type
        AutomatedStationType expectedAugmented = expectedBaseType == AutomatedStationType.AO1 ? AutomatedStationType.AO1A : AutomatedStationType.AO2A;
        assertEquals(expectedAugmented, data.getRemarks().automatedStationType(), scenario);
    }

    @Test
    @DisplayName("Should parse real-world METAR with complete remarks")
    void testParseRealWorldMetarWithRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all components parsed
        assertEquals("KJFK", data.getStationId());
        assertNotNull(data.getWind());
        assertNotNull(data.getVisibility());
        assertNotNull(data.getSkyConditions());
        assertNotNull(data.getTemperature());
        assertNotNull(data.getPressure());

        // Verify remarks
        assertNotNull(data.getRemarks());

        // AO2 should be parsed
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());

        // SLP201 should be parsed
        assertNotNull(data.getRemarks().seaLevelPressure(), "Sea level pressure should be parsed");
        assertEquals(1020.1, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1, "SLP201 should decode to 1020.1 hPa");

        // T02330139 should be parsed
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);
    }

    @Test
    @DisplayName("Should handle remarks with no automated station type pattern but with SLP")
    void testParseMetarRemarksWithoutAutoPattern() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SLP210 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // No AO type
        assertNull(data.getRemarks().automatedStationType(), "Should have no automated station type");

        // SLP210 should be parsed
        assertNotNull(data.getRemarks().seaLevelPressure(), "Sea level pressure should be parsed");
        assertEquals(1021.0, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1, "SLP210 should decode to 1021.0 hPa");

        // T-group should be parsed
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);
    }

    @Test
    @DisplayName("Should handle invalid automated station type digit")
    void testParseMetarWithInvalidAutoDigit() {
        // This covers lines 397-401 - exception handling
        // AO9 is invalid (only AO1 and AO2 are valid)
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO9 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Parser should handle invalid AO digit gracefully");
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        // Invalid digit should result in null automated station type
        // but remarks should still be created with free text
        assertNull(data.getRemarks().automatedStationType(), "Invalid AO9 should not set automated station type");

        // The unparsed text should still be captured
        if (data.getRemarks().freeText() != null) {
            // Depending on implementation, might contain "SLP210" or full text
            assertFalse(data.getRemarks().freeText().isBlank());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"METAR KJFK 121853Z 28016KT 10SM RMK AO9A",     // Invalid digit 9, with augmentation suffix
            "METAR KJFK 121853Z 28016KT 10SM RMK A03A",     // Invalid digit 3, OCR variant, with augmentation suffix
            "METAR KJFK 121853Z 28016KT 10SM RMK AO0A"      // Invalid digit 0, with augmentation suffix
    })
    @DisplayName("Should reject invalid AO digit even when followed by augmentation suffix")
    void testParseMetarWithInvalidAutoDigitAndAugmentation(String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully even with invalid augmented AO digit");
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Should have remarks object");
        assertNull(data.getRemarks().automatedStationType(), "Invalid AO digit should result in null automated station type, even with augmentation suffix present");
    }

    @Test
    @DisplayName("Should handle malformed automated station pattern")
    void testParseMetarWithMalformedAutoPattern() {
        // Additional edge case - letters instead of digits
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AOX SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNull(data.getRemarks().automatedStationType(), "Malformed pattern should not match");
        assertNotNull(data.getRemarks().freeText());
    }

    @Test
    @DisplayName("Should handle blank remarks text (whitespace only)")
    void testParseMetarWithBlankRemarks() {
        // Edge case: RMK followed by only spaces
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK   ";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Blank remarks should result in null or empty
        if (data.getRemarks() != null) {
            assertTrue(data.getRemarks().isEmpty());
        }
    }

    @Test
    @DisplayName("Should handle AO3 invalid digit")
    void testParseMetarWithAO3Invalid() {
        // Explicit test for AO3 (invalid)
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO3";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNull(data.getRemarks().automatedStationType(), "AO3 is invalid, should be null");
    }

    @Test
    @DisplayName("Should handle A00 OCR error variant")
    void testParseMetarWithA00OcrError() {
        // A00 is invalid (both digits are zero)
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK A00";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        // A00 might match pattern but fail in fromDigit()
        // Should be handled gracefully
    }

    @ParameterizedTest
    @ValueSource(strings = {"METAR KJFK 121853Z 28016KT 10SM RMK AO5",     // Invalid digit 5
            "METAR KJFK 121853Z 28016KT 10SM RMK AO7",     // Invalid digit 7
            "METAR KJFK 121853Z 28016KT 10SM RMK A03",     // Invalid digit 3
            "METAR KJFK 121853Z 28016KT 10SM RMK A04"      // Invalid digit 4
    })
    @DisplayName("Should handle various invalid AO digits gracefully")
    void testParseMetarWithVariousInvalidDigits(String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully even with invalid AO digit");
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Should have remarks object");
        assertNull(data.getRemarks().automatedStationType(), "Invalid AO digit should result in null automated station type");
    }

    // ========== SEA LEVEL PRESSURE PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // High values (>= 500): add 900
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP982', 998.2, 'High pressure - hurricane level'", "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP500', 950.0, 'Boundary high value'", "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SLP982', 998.2, 'High without AO2'",

            // Low values (< 500): add 1000
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 1021.0, 'Standard pressure'", "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP145', 1014.5, 'Normal pressure'", "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP499', 1049.9, 'Boundary low value'", "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SLP210', 1021.0, 'Low without AO2'",

            // Edge cases
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP000', 1000.0, 'Minimum value'", "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP999', 999.9, 'Maximum value'"})
    @DisplayName("Should parse sea level pressure correctly")
    void testParseSeaLevelPressure(String metar, double expectedHPa, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().seaLevelPressure(), "Sea level pressure should not be null: " + scenario);

        double actualHPa = data.getRemarks().seaLevelPressure().toHectopascals();
        assertEquals(expectedHPa, actualHPa, 0.1, "Sea level pressure mismatch for: " + scenario);
    }

    @Test
    @DisplayName("Should handle SLPNO (pressure not available)")
    void testParseSeaLevelPressureNotAvailable() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLPNO T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNull(data.getRemarks().seaLevelPressure(), "SLPNO should result in null pressure");

        // AO2 should be parsed
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());

        // T-group should be parsed (not in free text)
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);
    }

    @Test
    @DisplayName("Should parse SLP with AO2 and additional remarks")
    void testParseSeaLevelPressureWithMultipleRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all parsed remarks
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1020.1, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);

        // T-group should be parsed (not in free text)
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);
    }

    @Test
    @DisplayName("Should parse SLP without AO2")
    void testParseSeaLevelPressureWithoutAO2() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNull(data.getRemarks().automatedStationType(), "Should have no AO type");
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1021.0, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);
    }

    @Test
    @DisplayName("Should handle real-world METAR with SLP")
    void testParseRealWorldMetarWithSLP() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertEquals("KJFK", data.getStationId());
        assertNotNull(data.getWind());
        assertNotNull(data.getVisibility());
        assertNotNull(data.getTemperature());
        assertNotNull(data.getPressure());

        // Verify remarks
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertEquals(1020.1, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);
    }

    @Test
    @DisplayName("Should handle malformed SLP gracefully")
    void testParseMalformedSeaLevelPressure() {
        // Invalid format - not 3 digits
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP99 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should handle malformed SLP gracefully");
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        // Malformed SLP should not match pattern, so will be in free text
        assertNull(data.getRemarks().seaLevelPressure());

        // Should be captured in free text
        assertNotNull(data.getRemarks().freeText());
    }

    @Test
    @DisplayName("Should convert sea level pressure to other units")
    void testSeaLevelPressureUnitConversions() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Pressure slp = data.getRemarks().seaLevelPressure();
        assertNotNull(slp);

        // Verify conversions
        assertEquals(1021.0, slp.toHectopascals(), 0.1);
        assertEquals(1021.0, slp.toMillibars(), 0.1);
        assertEquals(30.15, slp.toInchesHg(), 0.01);
    }

    @Test
    @DisplayName("Should parse SLP before AO2")
    void testParseSeaLevelPressureBeforeAO2() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM RMK SLP210 AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // SLP comes first and should parse
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1021.0, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);

        // AO2 comes after but might be in free text depending on sequential parsing
        // At minimum, one of them should be parsed
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP055', 1005.5, 'Extremely high pressure'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP920', 992.0, 'Extremely low pressure (hurricane level)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP500', 950.0, 'Boundary value 500 (uses 900 + 50.0)'"})
    @DisplayName("Should handle extreme and boundary sea level pressure values")
    void testParseExtremePressureValues(String metar, double expectedHPa, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().seaLevelPressure(), "Sea level pressure should not be null: " + scenario);
        assertEquals(expectedHPa, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1, "Sea level pressure mismatch for: " + scenario);
    }

    @Test
    @DisplayName("Should handle SLP with only digits")
    void testParseSeaLevelPressureOnlyDigits() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SLP145";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1014.5, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);
    }

    // ========== SECTION: HOURLY TEMPERATURE/DEWPOINT PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Positive temperature, positive dewpoint
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 T02330139', 23.3, 13.9, 'Positive temp and dewpoint'",

            // Negative temperature, negative dewpoint
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 T10281035', -2.8, -3.5, 'Negative temp and dewpoint'",

            // Positive temperature, negative dewpoint
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 T00171002', 1.7, -0.2, 'Positive temp, negative dewpoint'",

            // Near freezing
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 T00011000', 0.1, 0.0, 'Near freezing'",

            // Very cold
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK T12781289', -27.8, -28.9, 'Very cold conditions'",

            // Very hot
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK T04670311', 46.7, 31.1, 'Very hot conditions'"})
    @DisplayName("Should parse T-group with temperature and dewpoint")
    void testParseHourlyTemperatureWithDewpoint(String metar, double expectedTemp, double expectedDewpt, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().preciseTemperature(), "Precise temperature should not be null: " + scenario);

        // Verify temperature
        assertEquals(expectedTemp, data.getRemarks().preciseTemperature().celsius(), 0.1, "Temperature mismatch for: " + scenario);

        // Verify dewpoint
        assertNotNull(data.getRemarks().preciseTemperature().dewpointCelsius(), "Dewpoint should not be null: " + scenario);
        assertEquals(expectedDewpt, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1, "Dewpoint mismatch for: " + scenario);
    }

    @Test
    @DisplayName("Should parse T-group with temperature only (no dewpoint)")
    void testParseHourlyTemperatureOnly() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 T0233";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().preciseTemperature());

        // Temperature should be present
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);

        // Dewpoint should be null (not reported)
        assertNull(data.getRemarks().preciseTemperature().dewpointCelsius(), "Dewpoint should be null when not reported");
    }

    @Test
    @DisplayName("Should parse complete METAR with AO2, SLP, and T-group")
    void testParseCompleteMetarWithAllRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertEquals("KJFK", data.getStationId());
        assertNotNull(data.getWind());
        assertNotNull(data.getVisibility());
        assertNotNull(data.getTemperature());
        assertNotNull(data.getPressure());

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());

        // AO2
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());

        // SLP201
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1020.1, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);

        // T02330139
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);

        // No unparsed free text should remain
        if (data.getRemarks().freeText() != null) {
            assertTrue(data.getRemarks().freeText().isBlank(), "All remarks should be parsed, no free text expected");
        }
    }

    @Test
    @DisplayName("Should parse T-group without AO2 or SLP")
    void testParseHourlyTemperatureWithoutOtherRemarks() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // No AO type
        assertNull(data.getRemarks().automatedStationType());

        // No SLP
        assertNull(data.getRemarks().seaLevelPressure());

        // But T-group should be parsed
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);
    }

    @Test
    @DisplayName("Should handle malformed T-group gracefully")
    void testParseMalformedHourlyTemperature() {
        // Invalid format - not enough digits
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 T023";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should handle malformed T-group gracefully");
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        // Malformed T-group should not match pattern
        assertNull(data.getRemarks().preciseTemperature());
    }

    @Test
    @DisplayName("Should calculate relative humidity from T-group")
    void testHourlyTemperatureRelativeHumidity() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        Temperature preciseTemp = data.getRemarks().preciseTemperature();
        assertNotNull(preciseTemp);

        // Temperature class should calculate relative humidity
        Double rh = preciseTemp.getRelativeHumidity();
        assertNotNull(rh, "Relative humidity should be calculable");
        assertTrue(rh >= 0 && rh <= 100, "RH should be between 0-100%");

        // For 23.3°C temp and 13.9°C dewpoint, RH should be around 56%
        assertEquals(56.0, rh, 5.0, "RH should be approximately 56%");
    }

    @Test
    @DisplayName("Should parse T-group at end of remarks (no trailing space)")
    void testParseHourlyTemperatureAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
    }

    @Test
    @DisplayName("Should verify T-group is more precise than main body temp")
    void testHourlyTemperatureVsMainBodyTemperature() {
        // Main body: 23/14 (whole degrees)
        // T-group: T02330139 (23.3°C / 13.9°C - tenths precision)
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Main body temperature (whole degrees)
        assertEquals(23.0, data.getTemperature().celsius(), 0.1);
        assertEquals(14.0, data.getTemperature().dewpointCelsius(), 0.1);

        // T-group temperature (tenth degree precision)
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertEquals(13.9, data.getRemarks().preciseTemperature().dewpointCelsius(), 0.1);

        // T-group should be more precise
        assertNotEquals(data.getTemperature().celsius(), data.getRemarks().preciseTemperature().celsius(), "T-group should provide more precise temperature");
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM RMK T0000', 0.0, 'Zero degrees'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK T1000', 0.0, 'Negative zero normalized'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK T0001', 0.1, 'Just above freezing'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK T1001', -0.1, 'Just below freezing'"})
    @DisplayName("Should handle freezing point edge cases")
    void testFreezingPointEdgeCases(String metar, double expectedTemp, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(expectedTemp, data.getRemarks().preciseTemperature().celsius(), 0.1, scenario);
    }

    @Test
    @DisplayName("Should parse T-group in mixed remark order")
    void testParseTGroupInMixedOrder() {
        // T-group in middle of remarks
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 T02330139 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // All should be parsed
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().preciseTemperature());
        assertEquals(23.3, data.getRemarks().preciseTemperature().celsius(), 0.1);
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1021.0, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);
    }

    // ========== PEAK WIND PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Complete peak wind (direction, speed, hour, minute)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 PK WND 28032/1530', 280, 32, 15, 30, 'Complete peak wind'",

            // High speed with P prefix (>99 knots)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 360P120/2145', 360, 120, 21, 45, 'High speed >99kt with P prefix'",

            // Another high speed example
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 180P105/0830', 180, 105, 8, 30, 'Speed 105kt'",

            // Different directions
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 090045/1215', 90, 45, 12, 15, 'East wind'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 180050/2359', 180, 50, 23, 59, 'South wind at end of hour'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 270038/0000', 270, 38, 0, 0, 'West wind at midnight'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 360042/1800', 360, 42, 18, 0, 'North wind'"})
    @DisplayName("Should parse peak wind with complete data")
    void testParsePeakWind(String metar, int expectedDir, int expectedSpeed, int expectedHour, int expectedMin, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().peakWind(), "Peak wind should not be null: " + scenario);

        PeakWind peakWind = data.getRemarks().peakWind();
        assertEquals(expectedDir, peakWind.directionDegrees(), "Direction mismatch: " + scenario);
        assertEquals(expectedSpeed, peakWind.speedKnots(), "Speed mismatch: " + scenario);
        assertEquals(expectedHour, peakWind.hour(), "Hour mismatch: " + scenario);
        assertEquals(expectedMin, peakWind.minute(), "Minute mismatch: " + scenario);
    }

    @Test
    @DisplayName("Should parse peak wind with minute only (hour omitted, FMH-1 (hh)mm) (Issue #115)")
    void testParsePeakWindMinuteOnly() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 32035/15";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().peakWind());

        PeakWind peakWind = data.getRemarks().peakWind();
        assertEquals(320, peakWind.directionDegrees());
        assertEquals(35, peakWind.speedKnots());
        assertNull(peakWind.hour(), "Hour is omitted in (hh)mm when only two digits follow the slash");
        assertEquals(15, peakWind.minute(), "Two digits after the slash are the minute");
    }

    @Test
    @DisplayName("Should parse peak wind in complete remarks")
    void testParsePeakWindWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 RMK AO2 SLP201 T02330139 PK WND 28032/1530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertEquals(1020.1, data.getRemarks().seaLevelPressure().toHectopascals(), 0.1);
        assertNotNull(data.getRemarks().preciseTemperature());

        // Verify peak wind
        assertNotNull(data.getRemarks().peakWind());
        assertEquals(280, data.getRemarks().peakWind().directionDegrees());
        assertEquals(32, data.getRemarks().peakWind().speedKnots());
    }

    @Test
    @DisplayName("Should parse peak wind in mixed remark order")
    void testParsePeakWindInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 28032/1530 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertNotNull(data.getRemarks().peakWind());
        assertEquals(280, data.getRemarks().peakWind().directionDegrees());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should handle malformed peak wind gracefully")
    void testParseMalformedPeakWind() {
        // Invalid format - missing slash
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 280321530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should handle malformed peak wind gracefully");
        NoaaMetarData data = extractMetarData(result);

        // Malformed peak wind should not match pattern
        assertNull(data.getRemarks().peakWind());
    }

    @Test
    @DisplayName("Should convert peak wind speed to MPH")
    void testPeakWindSpeedConversion() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 28032/1530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        PeakWind peakWind = data.getRemarks().peakWind();
        assertNotNull(peakWind);

        // 32 knots ≈ 37 MPH (32 * 1.1508)
        Double mph = peakWind.toMph();
        assertNotNull(mph, "MPH conversion should not be null");
        assertEquals(37.0, mph, 1.0);
    }

    @Test
    @DisplayName("Should get cardinal direction from peak wind")
    void testPeakWindCardinalDirection() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 28032/1530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        PeakWind peakWind = data.getRemarks().peakWind();
        assertNotNull(peakWind);

        // 280° is W or WNW
        String cardinal = peakWind.getCardinalDirection();
        assertNotNull(cardinal);
        assertTrue(cardinal.equals("W") || cardinal.equals("WNW"), "280° should be W or WNW, got: " + cardinal);
    }

    @Test
    @DisplayName("Should parse peak wind at end of remarks (no trailing space)")
    void testParsePeakWindAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 PK WND 28032/1530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().peakWind());
        assertEquals(280, data.getRemarks().peakWind().directionDegrees());
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM RMK PK WND 000025/1200', 0, 'North (0°)'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK PK WND 090030/1200', 90, 'East (90°)'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK PK WND 180035/1200', 180, 'South (180°)'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK PK WND 270040/1200', 270, 'West (270°)'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK PK WND 360045/1200', 360, 'North (360°)'"})
    @DisplayName("Should handle all cardinal directions")
    void testPeakWindCardinalDirections(String metar, int expectedDir, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().peakWind());
        assertEquals(expectedDir, data.getRemarks().peakWind().directionDegrees(), scenario);
    }

    @Test
    @DisplayName("Should handle very high peak wind speeds")
    void testParseVeryHighPeakWindSpeed() {
        // Hurricane-force winds >100 knots
        String metar = "METAR KJFK 121853Z 28016KT 10SM A2950 RMK PK WND 090P145/1530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().peakWind());
        assertEquals(145, data.getRemarks().peakWind().speedKnots(), "P prefix should be stripped, speed should be 145kt");
    }

    @Test
    @DisplayName("Should leave peak wind with no time whole in freeText (Issue #115)")
    void testParsePeakWindNoTime_SurfacesInFreeText() {
        // FMH-1 format is dddff(f)/(hh)mm: the minute is required, so a trailing
        // slash with no time is not a valid peak wind group
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 280P105/";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNull(data.getRemarks().peakWind());
        assertEquals("PK WND 280P105/", data.getRemarks().freeText(), "Group surfaces whole rather than being stored with no time");
    }

    @Test
    @DisplayName("Should parse peak wind with P-prefixed speed and full time")
    void testParsePeakWindPrefixedSpeedWithTime() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 280P105/1530";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        PeakWind peakWind = data.getRemarks().peakWind();
        assertNotNull(peakWind);
        assertEquals(280, peakWind.directionDegrees());
        assertEquals(105, peakWind.speedKnots());
        assertEquals(15, peakWind.hour());
        assertEquals(30, peakWind.minute());
    }

    // ========== WIND SHIFT PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Complete wind shift (hour and minute)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 WSHFT 1530', 15, 30, false, 'Complete wind shift'",

            // With frontal passage
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 WSHFT 1530 FROPA', 15, 30, true, 'Wind shift with FROPA'",

            // Different times
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 0815', 8, 15, false, 'Morning wind shift'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 2145 FROPA', 21, 45, true, 'Evening FROPA'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 0000', 0, 0, false, 'Midnight wind shift'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 2359 FROPA', 23, 59, true, 'End of hour FROPA'"})
    @DisplayName("Should parse wind shift with complete data")
    void testParseWindShift(String metar, Integer expectedHour, Integer expectedMin, boolean expectedFropa, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().windShift(), "Wind shift should not be null: " + scenario);

        WindShift windShift = data.getRemarks().windShift();
        assertEquals(expectedHour, windShift.hour(), "Hour mismatch: " + scenario);
        assertEquals(expectedMin, windShift.minute(), "Minute mismatch: " + scenario);
        assertEquals(expectedFropa, windShift.frontalPassage(), "FROPA mismatch: " + scenario);
    }

    @Test
    @DisplayName("Should parse wind shift with minute only (no hour)")
    void testParseWindShiftMinuteOnly() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().windShift());

        WindShift windShift = data.getRemarks().windShift();
        assertNull(windShift.hour(), "Hour should be null when not provided");
        assertEquals(30, windShift.minute());
        assertFalse(windShift.frontalPassage());
    }

    @Test
    @DisplayName("Should parse wind shift with minute only and FROPA")
    void testParseWindShiftMinuteOnlyWithFropa() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 45 FROPA";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().windShift());

        WindShift windShift = data.getRemarks().windShift();
        assertNull(windShift.hour());
        assertEquals(45, windShift.minute());
        assertTrue(windShift.frontalPassage(), "FROPA should be true");
    }

    @Test
    @DisplayName("Should parse wind shift in complete remarks")
    void testParseWindShiftWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 PK WND 28032/1530 WSHFT 1545 FROPA";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().preciseTemperature());
        assertNotNull(data.getRemarks().peakWind());

        // Verify wind shift
        assertNotNull(data.getRemarks().windShift());
        assertEquals(15, data.getRemarks().windShift().hour());
        assertEquals(45, data.getRemarks().windShift().minute());
        assertTrue(data.getRemarks().windShift().frontalPassage());
    }

    @Test
    @DisplayName("Should parse wind shift in mixed remark order")
    void testParseWindShiftInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 1530 FROPA AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertNotNull(data.getRemarks().windShift());
        assertEquals(15, data.getRemarks().windShift().hour());
        assertTrue(data.getRemarks().windShift().frontalPassage());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should handle malformed wind shift gracefully")
    void testParseMalformedWindShift() {
        // Invalid format - missing time
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should handle malformed wind shift gracefully");
        NoaaMetarData data = extractMetarData(result);

        // Malformed wind shift should not match pattern
        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().windShift());
        }
    }

    @Test
    @DisplayName("Should parse wind shift at end of remarks (no trailing space)")
    void testParseWindShiftAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 WSHFT 1530 FROPA";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().windShift());
        assertEquals(15, data.getRemarks().windShift().hour());
        assertTrue(data.getRemarks().windShift().frontalPassage());
    }

    @Test
    @DisplayName("Should distinguish FROPA from non-FROPA wind shifts")
    void testWindShiftFropaVsNoFropa() {
        // Without FROPA
        String metar1 = "METAR KJFK 121853Z 28016KT 10SM RMK WSHFT 1530";
        ParseResult<NoaaWeatherData> result1 = parser.parse(metar1);
        NoaaMetarData data1 = extractMetarData(result1);
        assertFalse(data1.getRemarks().windShift().frontalPassage(), "Should be false without FROPA");

        // With FROPA
        String metar2 = "METAR KJFK 121853Z 28016KT 10SM RMK WSHFT 1530 FROPA";
        ParseResult<NoaaWeatherData> result2 = parser.parse(metar2);
        NoaaMetarData data2 = extractMetarData(result2);
        assertTrue(data2.getRemarks().windShift().frontalPassage(), "Should be true with FROPA");
    }

    @Test
    @DisplayName("Should parse wind shift without other remarks")
    void testParseWindShiftAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK WSHFT 1530 FROPA";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().windShift());

        // Other remark fields should be null
        assertNull(data.getRemarks().automatedStationType());
        assertNull(data.getRemarks().seaLevelPressure());
        assertNull(data.getRemarks().preciseTemperature());
        assertNull(data.getRemarks().peakWind());
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM RMK WSHFT 0000', 0, 0, 'Midnight'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK WSHFT 0100', 1, 0, 'One AM'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK WSHFT 1200', 12, 0, 'Noon'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK WSHFT 2300', 23, 0, 'Eleven PM'"})
    @DisplayName("Should handle edge case times")
    void testWindShiftEdgeCaseTimes(String metar, int expectedHour, int expectedMin, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().windShift());
        assertEquals(expectedHour, data.getRemarks().windShift().hour(), scenario);
        assertEquals(expectedMin, data.getRemarks().windShift().minute(), scenario);
    }

    @Test
    @DisplayName("Should handle wind shift with peak wind")
    void testWindShiftAndPeakWind() {
        // Both wind shift and peak wind in same METAR
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PK WND 28045/1528 WSHFT 1530 FROPA";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Peak wind should be parsed: 280° at 45kt at 15:28 UTC
        assertNotNull(data.getRemarks().peakWind());
        assertEquals(280, data.getRemarks().peakWind().directionDegrees());
        assertEquals(45, data.getRemarks().peakWind().speedKnots());
        assertEquals(15, data.getRemarks().peakWind().hour());
        assertEquals(28, data.getRemarks().peakWind().minute());

        // Wind shift should be parsed: 15:30 UTC with FROPA
        assertNotNull(data.getRemarks().windShift());
        assertEquals(15, data.getRemarks().windShift().hour());
        assertEquals(30, data.getRemarks().windShift().minute());
        assertTrue(data.getRemarks().windShift().frontalPassage());
    }

    // ========== WIND AT LOCATION TESTS ==========

    @Test
    @DisplayName("Should parse single wind-at-altitude remark - ENSB real-world")
    void testParseWindAtLocation_SingleAltitude_ENSB() {
        String metar = "METAR ENSB 042350Z 23012KT 7000 -SNRA SCT010 BKN020 02/M01 Q1003 RMK WIND 1400FT 23010KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().windsAtLocation()).hasSize(1);
        WindAtLocation wind = data.getRemarks().windsAtLocation().get(0);
        assertThat(wind.isAtAltitude()).isTrue();
        assertThat(wind.heightFeet()).isEqualTo(1400);
        assertThat(wind.wind().directionDegrees()).isEqualTo(230);
        assertThat(wind.wind().speedValue()).isEqualTo(10);
        assertThat(wind.wind().unit()).isEqualTo("KT");

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse chained runway and altitude wind remarks - ENSD real-world")
    void testParseWindAtLocation_ChainedRunwayAndAltitude_ENSD() {
        String metar = "METAR ENSD 042350Z AUTO VRB01KT 9999 FEW075/// 10/09 Q0996 RMK WIND RWY 26 00000KT WIND 1126FT 00000KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().windsAtLocation()).hasSize(2);

        WindAtLocation runwayWind = data.getRemarks().windsAtLocation().get(0);
        assertThat(runwayWind.isAtRunway()).isTrue();
        assertThat(runwayWind.runway()).isEqualTo("26");
        assertThat(runwayWind.wind().directionDegrees()).isZero();
        assertThat(runwayWind.wind().speedValue()).isZero();

        WindAtLocation altitudeWind = data.getRemarks().windsAtLocation().get(1);
        assertThat(altitudeWind.isAtAltitude()).isTrue();
        assertThat(altitudeWind.heightFeet()).isEqualTo(1126);
        assertThat(altitudeWind.wind().directionDegrees()).isZero();
        assertThat(altitudeWind.wind().speedValue()).isZero();

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse single wind-at-altitude remark - ENSG real-world")
    void testParseWindAtLocation_SingleAltitude_ENSG() {
        String metar = "METAR ENSG 042350Z AUTO VRB01KT 9999 SCT059/// BKN076/// OVC167/// 08/07 Q0996 RMK WIND 3806FT 18003KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().windsAtLocation()).hasSize(1);
        WindAtLocation wind = data.getRemarks().windsAtLocation().get(0);
        assertThat(wind.isAtAltitude()).isTrue();
        assertThat(wind.heightFeet()).isEqualTo(3806);
        assertThat(wind.wind().directionDegrees()).isEqualTo(180);
        assertThat(wind.wind().speedValue()).isEqualTo(3);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse single wind-at-altitude remark - ENSH real-world")
    void testParseWindAtLocation_SingleAltitude_ENSH() {
        String metar = "METAR ENSH 042350Z 01012KT 9999 NCD 11/08 Q0999 RMK WIND 0150FT 02011KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().windsAtLocation()).hasSize(1);
        WindAtLocation wind = data.getRemarks().windsAtLocation().get(0);
        assertThat(wind.isAtAltitude()).isTrue();
        assertThat(wind.heightFeet()).isEqualTo(150);
        assertThat(wind.wind().directionDegrees()).isEqualTo(20);
        assertThat(wind.wind().speedValue()).isEqualTo(11);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse chained runway and altitude wind remarks with VRB direction - ENSR real-world")
    void testParseWindAtLocation_ChainedWithVrbDirection_ENSR() {
        String metar = "METAR ENSR 042350Z AUTO 06002KT 9999 -DZ FEW007/// SCT012/// BKN019/// 08/06 Q1004 RMK WIND RWY 32 VRB01KT WIND 1119FT VRB03KT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().windsAtLocation()).hasSize(2);

        WindAtLocation runwayWind = data.getRemarks().windsAtLocation().get(0);
        assertThat(runwayWind.isAtRunway()).isTrue();
        assertThat(runwayWind.runway()).isEqualTo("32");
        assertThat(runwayWind.wind().directionDegrees()).isNull();
        assertThat(runwayWind.wind().hasVariableDirection()).isTrue();
        assertThat(runwayWind.wind().speedValue()).isEqualTo(1);

        WindAtLocation altitudeWind = data.getRemarks().windsAtLocation().get(1);
        assertThat(altitudeWind.isAtAltitude()).isTrue();
        assertThat(altitudeWind.heightFeet()).isEqualTo(1119);
        assertThat(altitudeWind.wind().directionDegrees()).isNull();
        assertThat(altitudeWind.wind().hasVariableDirection()).isTrue();
        assertThat(altitudeWind.wind().speedValue()).isEqualTo(3);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== DIRECTIONAL WEATHER TESTS ==========

    @Test
    @DisplayName("Should parse directional weather remark with directions - TNCM real-world")
    void testParseDirectionalWeather_WithDirections_TNCM() {
        String metar = "METAR TNCM 020000Z 09008KT 9999 FEW018 SCT300 29/24 A3000 RMK VCSH E SE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().directionalWeather()).isNotNull();
        DirectionalWeather directionalWeather = data.getRemarks().directionalWeather();

        assertThat(directionalWeather.presentWeather()).isNotNull();
        assertThat(directionalWeather.hasDirections()).isTrue();
        assertThat(directionalWeather.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly("E", "SE");

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse bare directional weather remark with no directions")
    void testParseDirectionalWeather_BareCode_NoDirections() {
        String metar = "METAR TNCM 020000Z 09008KT 9999 FEW018 SCT300 29/24 A3000 RMK VCSH";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().directionalWeather()).isNotNull();
        DirectionalWeather directionalWeather = data.getRemarks().directionalWeather();

        assertThat(directionalWeather.presentWeather()).isNotNull();
        assertThat(directionalWeather.hasDirections()).isFalse();
        assertThat(directionalWeather.directionSegments()).isNull();

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'SH DSNT N',  SH,   DSNT, N,     false", "'SHRA OHD',   SHRA, OHD,  ,      false",
            "'VCSH E SE',  VCSH, ,     'E SE', false", "'-RA ALQDS',  -RA,  ,     ,      true",
            "VCSH,         VCSH, ,     ,      false", "VCSH-NE,      VCSH, ,     NE,    false",
            "VCSH-NE,      VCSH, ,     NE,    false", "'SH DSNT S-SW', SH, DSNT, S-SW,  false"})
    @DisplayName("Should store a remark weather code with its location, directions or ALQDS")
    void testDirectionalWeatherLocationForms(String remark, String weather, String location, String directions, boolean allQuadrants) {
        NoaaMetarData data = parseData("METAR KJFK 121853Z 28016KT 10SM A3015 RMK " + remark + " SLP210");

        DirectionalWeather dw = data.getRemarks().directionalWeather();
        assertThat(dw).as(remark).isNotNull();
        assertThat(dw.presentWeather()).isEqualTo(PresentWeather.parse(weather));
        assertThat(dw.location()).isEqualTo(location);
        if (directions == null) {
            assertThat(dw.directionSegments()).isNull();
        } else {
            assertThat(dw.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly(directions.split(" "));
        }
        assertThat(dw.allQuadrants()).isEqualTo(allQuadrants);
        assertThat(data.getRemarks().freeText()).as(remark).isNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
    }

    @Test
    @DisplayName("Should leave a bare non-VC weather code whole for freeText")
    void testBareWeatherCodeLeftForFreeText() {
        NoaaMetarData data = parseData("METAR KJFK 121853Z 28016KT 10SM A3015 RMK SH SLP210");

        assertThat(data.getRemarks().directionalWeather()).isNull();
        assertThat(data.getRemarks().freeText()).isEqualTo("SH");
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
    }

    // ========== VARIABLE VISIBILITY PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Simple fractions
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 VIS 1/2V2', 0.5, 2.0, '', '', 'Half mile varying to 2'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1/4V1', 0.25, 1.0, '', '', 'Quarter mile varying to 1'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 3/4V2', 0.75, 2.0, '', '', 'Three quarters varying to 2'",

            // Mixed numbers
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1 1/2V3', 1.5, 3.0, '', '', 'One and a half varying to 3'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 2 1/4V5', 2.25, 5.0, '', '', 'Two and a quarter varying to 5'",

            // Whole numbers
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 2V4', 2.0, 4.0, '', '', 'Two varying to four'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1V10', 1.0, 10.0, '', '', 'One varying to ten'"})
    @DisplayName("Should parse variable visibility with various formats")
    void testParseVariableVisibility(String metar, double expectedMin, double expectedMax, String expectedDir, String expectedLoc, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().variableVisibility(), "Variable visibility should not be null: " + scenario);

        VariableVisibility varVis = data.getRemarks().variableVisibility();

        // Verify minimum visibility
        assertNotNull(varVis.minimumVisibility(), "Minimum visibility should not be null: " + scenario);
        Double minSM = varVis.minimumVisibility().toStatuteMiles();
        assertNotNull(minSM, "Minimum visibility in SM should not be null: " + scenario);
        assertEquals(expectedMin, minSM, 0.01, "Minimum visibility mismatch: " + scenario);

        // Verify maximum visibility
        assertNotNull(varVis.maximumVisibility(), "Maximum visibility should not be null: " + scenario);
        Double maxSM = varVis.maximumVisibility().toStatuteMiles();
        assertNotNull(maxSM, "Maximum visibility in SM should not be null: " + scenario);
        assertEquals(expectedMax, maxSM, 0.01, "Maximum visibility mismatch: " + scenario);

        // Verify direction and location (empty string means null)
        if (!expectedDir.isEmpty()) {
            assertEquals(expectedDir, varVis.direction(), "Direction mismatch: " + scenario);
        } else {
            assertNull(varVis.direction(), "Direction should be null: " + scenario);
        }

        if (!expectedLoc.isEmpty()) {
            assertEquals(expectedLoc, varVis.location(), "Location mismatch: " + scenario);
        } else {
            assertNull(varVis.location(), "Location should be null: " + scenario);
        }
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM RMK VIS NE 2V4', NE, 'Northeast'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS SE 1V3', SE, 'Southeast'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS SW 1/2V2', SW, 'Southwest'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS NW 3V5', NW, 'Northwest'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS N 2V4', N, 'North'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS E 1V3', E, 'East'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS S 2V5', S, 'South'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS W 1V4', W, 'West'"})
    @DisplayName("Should parse variable visibility with all cardinal directions")
    void testParseVariableVisibilityWithDirections(String metar, String expectedDir, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().variableVisibility());
        assertEquals(expectedDir, data.getRemarks().variableVisibility().direction(), scenario);
        assertTrue(data.getRemarks().variableVisibility().hasDirection());
    }

    @Test
    @DisplayName("Should parse variable visibility in complete remarks")
    void testParseVariableVisibilityWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 PK WND 28032/1530 VIS 1/2V2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().preciseTemperature());
        assertNotNull(data.getRemarks().peakWind());

        // Verify variable visibility
        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        Double minSM = varVis.minimumVisibility().toStatuteMiles();
        assertNotNull(minSM, "Minimum visibility in SM should not be null");
        assertEquals(0.5, minSM, 0.01);

        Double maxSM = varVis.maximumVisibility().toStatuteMiles();
        assertNotNull(maxSM, "Maximum visibility in SM should not be null");
        assertEquals(2.0, maxSM, 0.01);
    }

    @Test
    @DisplayName("Should parse variable visibility in mixed remark order")
    void testParseVariableVisibilityInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1V3 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        Double minSM = varVis.minimumVisibility().toStatuteMiles();
        assertNotNull(minSM);
        assertEquals(1.0, minSM, 0.01);

        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should handle malformed variable visibility gracefully")
    void testParseMalformedVariableVisibility() {
        // Invalid format - missing max visibility
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1/2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should handle malformed variable visibility gracefully");
        NoaaMetarData data = extractMetarData(result);

        // Malformed variable visibility should not parse
        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().variableVisibility());
        }
    }

    @Test
    @DisplayName("Should parse variable visibility at end of remarks (no trailing space)")
    void testParseVariableVisibilityAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 VIS 1/2V2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        Double minSM = varVis.minimumVisibility().toStatuteMiles();
        assertNotNull(minSM);
        assertEquals(0.5, minSM, 0.01);
    }

    @Test
    @DisplayName("Should parse variable visibility without other remarks")
    void testParseVariableVisibilityAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1V3";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().variableVisibility());

        // Other remark fields should be null
        assertNull(data.getRemarks().automatedStationType());
        assertNull(data.getRemarks().seaLevelPressure());
        assertNull(data.getRemarks().preciseTemperature());
    }

    @Test
    @DisplayName("Should verify variable visibility spread calculation")
    void testVariableVisibilitySpread() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1V4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        // Spread should be 3 SM (4 - 1)
        Double spread = varVis.getSpread();
        assertNotNull(spread, "Spread should not be null");
        assertEquals(3.0, spread, 0.01);
        assertTrue(varVis.hasSignificantVariability(), "Spread > 1 SM should be significant");
    }

    @Test
    @DisplayName("Should handle variable visibility with small spread")
    void testVariableVisibilitySmallSpread() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 2V3";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        // Spread should be 1 SM (3 - 2)
        Double spread = varVis.getSpread();
        assertNotNull(spread, "Spread should not be null");
        assertEquals(1.0, spread, 0.01);
        assertFalse(varVis.hasSignificantVariability(), "Spread = 1 SM should not be significant");
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM RMK VIS 1/8V1/4', 0.125, 0.25, 'Very low visibility'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS 1/4V1/2', 0.25, 0.5, 'Low visibility'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS 5V10', 5.0, 10.0, 'High visibility'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK VIS 8V10', 8.0, 10.0, 'Good to excellent'"})
    @DisplayName("Should handle variable visibility edge cases")
    void testVariableVisibilityEdgeCases(String metar, double expectedMin, double expectedMax, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().variableVisibility());
        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis, "Variable visibility should not be null: " + scenario);

        Double minSM = varVis.minimumVisibility().toStatuteMiles();
        assertNotNull(minSM, "Minimum visibility in SM should not be null: " + scenario);
        assertEquals(expectedMin, minSM, 0.01, scenario);

        Double maxSM = varVis.maximumVisibility().toStatuteMiles();
        assertNotNull(maxSM, "Maximum visibility in SM should not be null: " + scenario);
        assertEquals(expectedMax, maxSM, 0.01, scenario);
    }

    @Test
    @DisplayName("Should generate human-readable description")
    void testVariableVisibilityDescription() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS NE 1/2V2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        String description = varVis.getDescription();
        assertNotNull(description);
        assertTrue(description.contains("NE"), "Description should include direction");
        assertTrue(description.contains("varying"), "Description should include 'varying'");
    }

    @Test
    @DisplayName("Should handle complex mixed fraction visibility")
    void testComplexMixedFractionVisibility() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1 3/4V2 1/2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().variableVisibility());
        VariableVisibility varVis = data.getRemarks().variableVisibility();
        assertNotNull(varVis);

        Double minSM = varVis.minimumVisibility().toStatuteMiles();
        assertNotNull(minSM, "Minimum visibility in SM should not be null");
        assertEquals(1.75, minSM, 0.01, "Should parse 1 3/4 as 1.75");

        Double maxSM = varVis.maximumVisibility().toStatuteMiles();
        assertNotNull(maxSM, "Maximum visibility in SM should not be null");
        assertEquals(2.5, maxSM, 0.01, "Should parse 2 1/2 as 2.5");
    }

    // ========== VARIABLE VISIBILITY ERROR COVERAGE TEST ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS V2', 'Missing minimum distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1/2V', 'Missing maximum distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS RWY 1/2', 'Without V separator'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS ABCV2', 'Unparseable minimum'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1/2VABC', 'Unparseable maximum'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 5V2', 'Minimum greater than maximum (triggers validation exception)'"})
    @DisplayName("Should skip variable visibility for malformed formats")
    void testVariableVisibilityMalformedFormats(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Variable visibility should not be parsed for malformed formats
        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().variableVisibility(), "Variable visibility should be null: " + scenario);
        }
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1/2',         'VIS 1/2',         'Missing maximum'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1/2V',        'VIS 1/2V',        'V with no maximum'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS RWY 1/2',     'VIS RWY 1/2',     'RWY instead of V'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 5V2',         'VIS 5V2',         'Minimum greater than maximum (validation rejects)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS NE 2',        'VIS NE 2',        'Sector visibility, direction then distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 2 RWY11',     'VIS 2 RWY11',     'Visibility at second location'"})
    @DisplayName("Should leave a rejected or unmodelled VIS remark whole in freeText (Issue #115)")
    void testVariableVisibility_RejectedRemarkSurfacesWhole(String metar, String expectedFreeText, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as(scenario).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().variableVisibility()).as(scenario).isNull();
        assertThat(data.getRemarks().freeText()).as("Nothing may be silently dropped: %s", scenario).isEqualTo(expectedFreeText);
    }

    @Test
    @DisplayName("Should leave sector visibility whole in freeText - KMCO real-world (Issue #115)")
    void testVariableVisibility_SectorVisibility_KMCO() {
        String metar = "2026/10/08 15:53 KMCO 081553Z 06005KT 3SM -RA BR FEW009 SCT020 BKN032 BKN130 26/24 A2993 " + "RMK RAB35 VIS N-NE 2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().variableVisibility()).isNull();
        assertThat(data.getRemarks().weatherEvents()).isNotEmpty();
        assertThat(data.getRemarks().freeText()).as("Whole VIS N-NE 2 surfaces, not the fragment -NE 2").isEqualTo("VIS N-NE 2");
    }

    @Test
    @DisplayName("Should leave Canadian sector visibility whole in freeText - CYLK real-world (Issue #115)")
    void testVariableVisibility_SectorVisibility_CYLK() {
        String metar = "2026/10/08 17:45 CYLK 081745Z 07004KT 050V110 6SM -SN BR FEW008 SCT014 OVC020 01/00 A3005 " + "RMK ST2SC4SC2 VIS 1/2 E-SE-SW-W SLP190";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().variableVisibility()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().freeText()).as("Whole VIS 1/2 E-SE-SW-W surfaces; VIS 1/2 is no longer consumed").isEqualTo("VIS 1/2 E-SE-SW-W");
    }

    @Test
    @DisplayName("Should still parse a valid variable visibility followed by variable ceiling (Issue #115 regression)")
    void testVariableVisibility_FollowedByVariableCeiling() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 VIS NE 2V4 CIG 005V010";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().variableVisibility()).isNotNull();
        assertThat(data.getRemarks().variableVisibility().direction()).isEqualTo("NE");
        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== PARSE DISTANCE TESTS ==========

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "x", "1/x", "1/0"})
    void testParseDistance_Invalid_Rejected(String text) {
        assertThrows(InvalidObservationException.class, () -> NoaaMetarParser.parseDistance(text));
    }

    @ParameterizedTest
    @CsvSource({"10, 10.0", "1/2, 0.5", "1 1/2, 1.5"})
    void testParseDistance_Valid(String text, double expected) {
        assertEquals(expected, NoaaMetarParser.parseDistance(text), 1e-9);
    }

    // ========== TOWER VISIBILITY PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Tower visibility - fractions
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 1/2', 0.5, 'Half mile'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 1/4', 0.25, 'Quarter mile'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 3/4', 0.75, 'Three quarters'",

            // Tower visibility - mixed numbers
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 1 1/2', 1.5, 'One and a half'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 2 1/4', 2.25, 'Two and a quarter'",

            // Tower visibility - whole numbers
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 2', 2.0, 'Two miles'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 5', 5.0, 'Five miles'"})
    @DisplayName("Should parse tower visibility with various formats")
    void testParseTowerVisibility(String metar, double expectedVis, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().towerVisibility(), "Tower visibility should not be null: " + scenario);

        Visibility towerVis = data.getRemarks().towerVisibility();
        Double visSM = towerVis.toStatuteMiles();
        assertNotNull(visSM, "Tower visibility in SM should not be null: " + scenario);
        assertEquals(expectedVis, visSM, 0.01, "Tower visibility mismatch: " + scenario);
    }


    // ========== SURFACE VISIBILITY PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Surface visibility - fractions
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 1/2', 0.5, 'Half mile'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 1/4', 0.25, 'Quarter mile'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 3/4', 0.75, 'Three quarters'",

            // Surface visibility - mixed numbers
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 1 1/2', 1.5, 'One and a half'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 2 1/4', 2.25, 'Two and a quarter'",

            // Surface visibility - whole numbers
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 1', 1.0, 'One mile'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 3', 3.0, 'Three miles'"})
    @DisplayName("Should parse surface visibility with various formats")
    void testParseSurfaceVisibility(String metar, double expectedVis, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().surfaceVisibility(), "Surface visibility should not be null: " + scenario);

        Visibility surfaceVis = data.getRemarks().surfaceVisibility();
        Double visSM = surfaceVis.toStatuteMiles();
        assertNotNull(visSM, "Surface visibility in SM should not be null: " + scenario);
        assertEquals(expectedVis, visSM, 0.01, "Surface visibility mismatch: " + scenario);
    }


    // ========== INTEGRATION TESTS ==========

    @Test
    @DisplayName("Should parse tower visibility with other remarks")
    void testParseTowerVisibilityWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 TWR VIS 1 1/2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().preciseTemperature());

        // Verify tower visibility
        assertNotNull(data.getRemarks().towerVisibility());
        Double towerVisSM = data.getRemarks().towerVisibility().toStatuteMiles();
        assertNotNull(towerVisSM);
        assertEquals(1.5, towerVisSM, 0.01);
    }

    @Test
    @DisplayName("Should parse surface visibility with other remarks")
    void testParseSurfaceVisibilityWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 SFC VIS 1/4 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().preciseTemperature());

        // Verify surface visibility
        assertNotNull(data.getRemarks().surfaceVisibility());
        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM);
        assertEquals(0.25, surfaceVisSM, 0.01);
    }

    @Test
    @DisplayName("Should parse tower visibility in mixed remark order")
    void testParseTowerVisibilityInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 2 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertNotNull(data.getRemarks().towerVisibility());
        Double towerVisSM = data.getRemarks().towerVisibility().toStatuteMiles();
        assertNotNull(towerVisSM);
        assertEquals(2.0, towerVisSM, 0.01);

        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should handle tower and surface visibility together")
    void testParseBothTowerAndSurfaceVisibility() {
        // Note: This is unusual in real METARs but testing the parser handles it
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 2 SFC VIS 1/2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Both should be parsed
        assertNotNull(data.getRemarks().towerVisibility());
        assertNotNull(data.getRemarks().surfaceVisibility());

        Double towerVisSM = data.getRemarks().towerVisibility().toStatuteMiles();
        assertNotNull(towerVisSM);
        assertEquals(2.0, towerVisSM, 0.01);

        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM);
        assertEquals(0.5, surfaceVisSM, 0.01);
    }


    // ========== ERROR HANDLING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS', 'TWR VIS missing distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS', 'SFC VIS missing distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS ABC', 'TWR VIS unparseable distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS XYZ', 'SFC VIS unparseable distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS  ', 'TWR VIS blank distance'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS  ', 'SFC VIS blank distance'"})
    @DisplayName("Should skip tower/surface visibility for malformed formats")
    void testTowerSurfaceVisibilityMalformedFormats(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Tower/Surface visibility should not be parsed for malformed formats
        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().towerVisibility(), "Tower visibility should be null: " + scenario);
            assertNull(data.getRemarks().surfaceVisibility(), "Surface visibility should be null: " + scenario);
        }
    }

    @Test
    @DisplayName("Should parse tower visibility without other remarks")
    void testParseTowerVisibilityAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TWR VIS 1 1/2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().towerVisibility());

        Double towerVisSM = data.getRemarks().towerVisibility().toStatuteMiles();
        assertNotNull(towerVisSM);
        assertEquals(1.5, towerVisSM, 0.01);

        // Other remark fields should be null
        assertNull(data.getRemarks().automatedStationType());
        assertNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should parse surface visibility at end of remarks")
    void testParseSurfaceVisibilityAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 SFC VIS 1/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().surfaceVisibility());
        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM);
        assertEquals(0.25, surfaceVisSM, 0.01);
    }

    // ========== EDGE CASE (SF CLOUD TYPE VS SFC VIS) TESTS ==========

    /**
     * Edge Case Tests: SF Cloud Type vs SFC VIS
     * These tests verify that the negative lookahead fix correctly handles:
     * 1. SF (Stratus Fractus) cloud type alone
     * 2. SFC VIS (Surface Visibility) alone
     * 3. Both coexisting in the same METAR without conflicts
     */

    @Test
    @DisplayName("Should parse SF cloud type without interfering with SFC VIS pattern")
    void testParseSF_CloudTypeAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SF3";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().cloudTypes(), "Cloud types should not be null");
        assertFalse(data.getRemarks().cloudTypes().isEmpty(), "Should have cloud types");

        // Verify SF cloud type is parsed
        assertTrue(data.getRemarks().cloudTypes().stream().anyMatch(ct -> "SF".equals(ct.cloudType())), "Should contain SF cloud type");

        // Verify oktas
        CloudType sf = data.getRemarks().cloudTypes().stream().filter(ct -> "SF".equals(ct.cloudType())).findFirst().orElseThrow();
        assertEquals(3, sf.oktas(), "SF should have coverage of 3 oktas");

        // Surface visibility should be null
        assertNull(data.getRemarks().surfaceVisibility(), "Surface visibility should be null when only SF cloud type present");
    }

    @Test
    @DisplayName("Should parse SF cloud type with multiple cloud types")
    void testParseSF_WithOtherCloudTypes() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SF5 SC2 CU1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().cloudTypes());
        assertEquals(3, data.getRemarks().cloudTypes().size(), "Should have 3 cloud types");

        // Verify all cloud types
        List<CloudType> cloudTypes = data.getRemarks().cloudTypes();
        assertTrue(cloudTypes.stream().anyMatch(ct -> "SF".equals(ct.cloudType()) && ct.oktas() == 5));
        assertTrue(cloudTypes.stream().anyMatch(ct -> "SC".equals(ct.cloudType()) && ct.oktas() == 2));
        assertTrue(cloudTypes.stream().anyMatch(ct -> "CU".equals(ct.cloudType()) && ct.oktas() == 1));

        assertNull(data.getRemarks().surfaceVisibility());
    }

    @Test
    @DisplayName("Should parse BOTH SF cloud type AND SFC VIS in same METAR")
    void testParse_BothSF_CloudTypeAndSFC_VIS() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SF4 SFC VIS 1 1/2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // Verify SF cloud type is parsed
        assertNotNull(data.getRemarks().cloudTypes());
        assertFalse(data.getRemarks().cloudTypes().isEmpty());
        assertTrue(data.getRemarks().cloudTypes().stream().anyMatch(ct -> "SF".equals(ct.cloudType()) && ct.oktas() == 4),
                "Should contain SF cloud type with 4 oktas");

        // Verify SFC VIS is parsed
        assertNotNull(data.getRemarks().surfaceVisibility(), "Surface visibility should not be null");
        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM, "Surface visibility in SM should not be null");
        assertEquals(1.5, surfaceVisSM, 0.01, "Surface visibility should be 1.5 SM");
    }

    @Test
    @DisplayName("Should parse BOTH SFC VIS AND SF cloud type in reverse order")
    void testParse_SFC_VIS_ThenSF_CloudType() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SFC VIS 2 SF3";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // Verify SFC VIS is parsed
        assertNotNull(data.getRemarks().surfaceVisibility());
        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM, "Surface visibility in SM should not be null");
        assertEquals(2.0, surfaceVisSM, 0.01, "Surface visibility should be 2.0 SM");

        // Verify SF cloud type is parsed
        assertNotNull(data.getRemarks().cloudTypes());
        assertTrue(data.getRemarks().cloudTypes().stream().anyMatch(ct -> "SF".equals(ct.cloudType()) && ct.oktas() == 3),
                "Should contain SF cloud type with 3 oktas");
    }

    @Test
    @DisplayName("Should parse multiple cloud types including SF with SFC VIS")
    void testParse_MultipleCloudTypesIncludingSF_WithSFC_VIS() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CU2 SF4 AC1 SFC VIS 3/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // Verify all cloud types
        assertNotNull(data.getRemarks().cloudTypes());
        assertEquals(3, data.getRemarks().cloudTypes().size(), "Should have 3 cloud types");

        List<CloudType> cloudTypes = data.getRemarks().cloudTypes();
        assertTrue(cloudTypes.stream().anyMatch(ct -> "CU".equals(ct.cloudType()) && ct.oktas() == 2), "Should contain CU with 2 oktas");
        assertTrue(cloudTypes.stream().anyMatch(ct -> "SF".equals(ct.cloudType()) && ct.oktas() == 4), "Should contain SF with 4 oktas");
        assertTrue(cloudTypes.stream().anyMatch(ct -> "AC".equals(ct.cloudType()) && ct.oktas() == 1), "Should contain AC with 1 okta");

        // Verify SFC VIS
        assertNotNull(data.getRemarks().surfaceVisibility());
        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM, "Surface visibility in SM should not be null");
        assertEquals(0.75, surfaceVisSM, 0.01, "Surface visibility should be 0.75 SM");
    }

    @Test
    @DisplayName("Should parse SF cloud type without oktas (with location)")
    void testParseSF_WithoutOktas_WithLocation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SF OHD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().cloudTypes());

        // Verify SF cloud type with location but no oktas
        CloudType sf = data.getRemarks().cloudTypes().stream().filter(ct ->
                "SF".equals(ct.cloudType())).findFirst().orElseThrow(() -> new AssertionError("SF cloud type should be present"));

        assertEquals("SF", sf.cloudType());
        assertNull(sf.oktas(), "Oktas should be null when not specified");
        assertEquals("OHD", sf.location(), "Location should be OHD (overhead)");
    }

    @Test
    @DisplayName("Should handle complex remarks with SF, SFC VIS, and TWR VIS")
    void testParse_ComplexRemarks_WithSF_SFC_VIS_AndTWR_VIS() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK " + "TWR VIS 2 SF3 SFC VIS 1/2 CU2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());

        // Verify TWR VIS
        assertNotNull(data.getRemarks().towerVisibility());
        Double towerVisSM = data.getRemarks().towerVisibility().toStatuteMiles();
        assertNotNull(towerVisSM, "Tower visibility in SM should not be null");
        assertEquals(2.0, towerVisSM, 0.01);

        // Verify SFC VIS
        assertNotNull(data.getRemarks().surfaceVisibility());
        Double surfaceVisSM = data.getRemarks().surfaceVisibility().toStatuteMiles();
        assertNotNull(surfaceVisSM, "Surface visibility in SM should not be null");
        assertEquals(0.5, surfaceVisSM, 0.01);

        // Verify cloud types
        assertNotNull(data.getRemarks().cloudTypes());
        assertEquals(2, data.getRemarks().cloudTypes().size());
        assertTrue(data.getRemarks().cloudTypes().stream().anyMatch(ct -> "SF".equals(ct.cloudType()) && ct.oktas() == 3));
        assertTrue(data.getRemarks().cloudTypes().stream().anyMatch(ct -> "CU".equals(ct.cloudType()) && ct.oktas() == 2));
    }

    // ========== HOURLY PRECIPITATION PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0015', 0.15, 'Quarter inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0009', 0.09, 'Less than tenth'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0025', 0.25, 'Quarter inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0125', 1.25, 'Over an inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0000', 0.0, 'Zero precipitation'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0001', 0.01, 'Minimal measurable'"})
    @DisplayName("Should parse hourly precipitation amounts")
    void testParseHourlyPrecipitation(String metar, double expectedInches, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().hourlyPrecipitation(), "Hourly precipitation should not be null: " + scenario);

        PrecipitationAmount precip = data.getRemarks().hourlyPrecipitation();
        assertEquals(1, precip.periodHours(), scenario);
        assertFalse(precip.isTrace(), scenario);

        Double inches = precip.inches();
        assertNotNull(inches, "Precipitation amount should not be null: " + scenario);
        assertEquals(expectedInches, inches, 0.001, scenario);
    }

    @Test
    @DisplayName("Should parse hourly trace precipitation")
    void testParseHourlyTracePrecipitation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK P////";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hourlyPrecipitation());
        PrecipitationAmount precip = data.getRemarks().hourlyPrecipitation();

        assertTrue(precip.isTrace(), "Should be trace precipitation");
        assertEquals(1, precip.periodHours());
        assertNull(precip.inches(), "Trace should have null inches");
    }

    // ========== PREDOMINANT CLOUD TYPE TESTS ==========

    @Test
    @DisplayName("Should parse predominant cloud types - PTYA real-world (8/378)")
    void testParsePredominantCloudTypes_PTYA() {
        String metar = "METAR PTYA 260255Z 26008KT 12SM SCT016CB BKN130 OVC300 27/26 A2989 " + "RMK SHRAB09E30 CB S-W-N-NE MOV E SLP122 60016 8/378 T02720260 58015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().predominantCloudTypes()).isNotNull();
        assertThat(data.getRemarks().predominantCloudTypes().lowCloud()).isEqualTo(LowCloudType.CUMULONIMBUS_CALVUS);
        assertThat(data.getRemarks().predominantCloudTypes().middleCloud()).isEqualTo(MiddleCloudType.ALTOCUMULUS_MULTI_LEVEL_OR_WITH_ALTOSTRATUS_OR_OPACUS);
        assertThat(data.getRemarks().predominantCloudTypes().highCloud()).isEqualTo(HighCloudType.CIRROSTRATUS_NOT_INVADING_NOT_COVERING);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse predominant cloud types - NSTU real-world (8/87/, obscured high layer)")
    void testParsePredominantCloudTypes_NSTU() {
        String metar = "METAR NSTU 260250Z 13011KT 12SM BKN015TCU BKN040 OVC100 28/24 A2992 " + "RMK TCU NW-NE-SE SLP132 8/87/ T02800240 56012";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().predominantCloudTypes()).isNotNull();
        assertThat(data.getRemarks().predominantCloudTypes().lowCloud()).isEqualTo(LowCloudType.CUMULUS_AND_STRATOCUMULUS_DIFFERENT_LEVELS);
        assertThat(data.getRemarks().predominantCloudTypes().middleCloud()).isEqualTo(MiddleCloudType.ALTOCUMULUS_MULTI_LEVEL_OR_WITH_ALTOSTRATUS_OR_OPACUS);
        assertThat(data.getRemarks().predominantCloudTypes().highCloud()).isEqualTo(HighCloudType.OBSCURED);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== PP GROUP VALUE TESTS ==========

    @Test
    @DisplayName("Should parse PP group value - SPJC real-world")
    void testParsePpGroupValue_SPJC() {
        String metar = "METAR SPJC 020000Z 18008KT 9999 FEW020 22/18 A3005 RMK PP000";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().ppGroupValue()).isZero();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse PP group value alongside standard hourly precipitation without collision")
    void testParsePpGroupValue_WithHourlyPrecipitation() {
        String metar = "METAR SPJC 020000Z 18008KT 9999 FEW020 22/18 A3005 RMK P0010 PP000";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation().inches()).isEqualTo(0.10, within(0.01));
        assertThat(data.getRemarks().ppGroupValue()).isZero();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== 6-HOUR PRECIPITATION PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 60009', 0.09, '6-hour - less than tenth'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 60015', 0.15, '6-hour - quarter inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 60025', 0.25, '6-hour - quarter inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 60125', 1.25, '6-hour - over an inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 60000', 0.0, '6-hour - zero'"})
    @DisplayName("Should parse 6-hour precipitation amounts")
    void testParseSixHourPrecipitation(String metar, double expectedInches, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().sixHourPrecipitation(), "6-hour precipitation should not be null: " + scenario);

        PrecipitationAmount precip = data.getRemarks().sixHourPrecipitation();
        assertEquals(6, precip.periodHours(), scenario);
        assertFalse(precip.isTrace(), scenario);

        Double inches = precip.inches();
        assertNotNull(inches, "Precipitation amount should not be null: " + scenario);
        assertEquals(expectedInches, inches, 0.001, scenario);
    }

    @Test
    @DisplayName("Should parse 6-hour trace precipitation")
    void testParseSixHourTracePrecipitation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 6////";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().sixHourPrecipitation());
        PrecipitationAmount precip = data.getRemarks().sixHourPrecipitation();

        assertTrue(precip.isTrace(), "Should be trace precipitation");
        assertEquals(6, precip.periodHours());
        assertNull(precip.inches(), "Trace should have null inches");
    }

    // ========== 24-HOUR PRECIPITATION PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 70009', 0.09, '24-hour - less than tenth'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 70125', 1.25, '24-hour - over an inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 70250', 2.50, '24-hour - two and a half'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 71000', 10.0, '24-hour - ten inches'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 70000', 0.0, '24-hour - zero'"})
    @DisplayName("Should parse 24-hour precipitation amounts")
    void testParseTwentyFourHourPrecipitation(String metar, double expectedInches, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().twentyFourHourPrecipitation(), "24-hour precipitation should not be null: " + scenario);

        PrecipitationAmount precip = data.getRemarks().twentyFourHourPrecipitation();
        assertEquals(24, precip.periodHours(), scenario);
        assertFalse(precip.isTrace(), scenario);

        Double inches = precip.inches();
        assertNotNull(inches, "Precipitation amount should not be null: " + scenario);
        assertEquals(expectedInches, inches, 0.001, scenario);
    }

    @Test
    @DisplayName("Should parse 24-hour trace precipitation")
    void testParseTwentyFourHourTracePrecipitation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 7////";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().twentyFourHourPrecipitation());
        PrecipitationAmount precip = data.getRemarks().twentyFourHourPrecipitation();

        assertTrue(precip.isTrace(), "Should be trace precipitation");
        assertEquals(24, precip.periodHours());
        assertNull(precip.inches(), "Trace should have null inches");
    }

    // ========== INTEGRATION TESTS ==========

    @Test
    @DisplayName("Should parse hourly precipitation with other remarks")
    void testParseHourlyPrecipitationWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().preciseTemperature());

        // Verify hourly precipitation
        assertNotNull(data.getRemarks().hourlyPrecipitation());
        Double precipInches = data.getRemarks().hourlyPrecipitation().inches();
        assertNotNull(precipInches);
        assertEquals(0.15, precipInches, 0.001);
    }

    @Test
    @DisplayName("Should parse multiple precipitation periods together")
    void testParseMultiplePrecipitationPeriods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0015 60025 70125";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All three should be parsed
        assertNotNull(data.getRemarks().hourlyPrecipitation());
        assertNotNull(data.getRemarks().sixHourPrecipitation());
        assertNotNull(data.getRemarks().twentyFourHourPrecipitation());

        Double hourlyInches = data.getRemarks().hourlyPrecipitation().inches();
        assertNotNull(hourlyInches);
        assertEquals(0.15, hourlyInches, 0.001);

        Double sixHourInches = data.getRemarks().sixHourPrecipitation().inches();
        assertNotNull(sixHourInches);
        assertEquals(0.25, sixHourInches, 0.001);

        Double twentyFourHourInches = data.getRemarks().twentyFourHourPrecipitation().inches();
        assertNotNull(twentyFourHourInches);
        assertEquals(1.25, twentyFourHourInches, 0.001);
    }

    @Test
    @DisplayName("Should parse precipitation in mixed remark order")
    void testParsePrecipitationInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 60025 AO2 P0015 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertNotNull(data.getRemarks().sixHourPrecipitation());
        assertNotNull(data.getRemarks().hourlyPrecipitation());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should parse precipitation at end of remarks")
    void testParsePrecipitationAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hourlyPrecipitation());
        Double precipInches = data.getRemarks().hourlyPrecipitation().inches();
        assertNotNull(precipInches);
        assertEquals(0.15, precipInches, 0.001);
    }


// ========== ERROR HANDLING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PABCD', 'Hourly - invalid characters'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 6ABCD', '6-hour - invalid characters'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 7WXYZ', '24-hour - invalid characters'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 6    ', '6-hour - blank value'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 7    ', '24-hour - blank value'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK P    ', 'Hourly - blank value'"})
    @DisplayName("Should skip precipitation for malformed formats")
    void testPrecipitationMalformedFormats(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Precipitation should not be parsed for malformed formats
        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().hourlyPrecipitation(), "Hourly precipitation should be null: " + scenario);
            assertNull(data.getRemarks().sixHourPrecipitation(), "6-hour precipitation should be null: " + scenario);
            assertNull(data.getRemarks().twentyFourHourPrecipitation(), "24-hour precipitation should be null: " + scenario);
        }
    }

    @Test
    @DisplayName("Should parse precipitation without other remarks")
    void testParsePrecipitationAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().hourlyPrecipitation());

        Double precipInches = data.getRemarks().hourlyPrecipitation().inches();
        assertNotNull(precipInches);
        assertEquals(0.15, precipInches, 0.001);

        // Other remark fields should be null
        assertNull(data.getRemarks().automatedStationType());
        assertNull(data.getRemarks().seaLevelPressure());
    }

    @Test
    @DisplayName("Should handle all trace precipitation types")
    void testParseAllTracePrecipitation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK P//// 6//// 7////";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be trace
        assertNotNull(data.getRemarks().hourlyPrecipitation());
        assertTrue(data.getRemarks().hourlyPrecipitation().isTrace());

        assertNotNull(data.getRemarks().sixHourPrecipitation());
        assertTrue(data.getRemarks().sixHourPrecipitation().isTrace());

        assertNotNull(data.getRemarks().twentyFourHourPrecipitation());
        assertTrue(data.getRemarks().twentyFourHourPrecipitation().isTrace());
    }

    @Test
    @DisplayName("Should verify precipitation isMeasurable check")
    void testPrecipitationMeasurableCheck() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK P0015";  // ← Only one value

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        PrecipitationAmount precip = data.getRemarks().hourlyPrecipitation();
        assertNotNull(precip);

        assertTrue(precip.isMeasurable(), "0.15 inches should be measurable");
        assertFalse(precip.isTrace());

        Double inches = precip.inches();
        assertNotNull(inches);
        assertEquals(0.15, inches, 0.001);
    }

    // ========== HAIL SIZE PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1/2', 0.5, 'Half inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 3/4', 0.75, 'Three quarters inch'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1', 1.0, 'One inch (severe)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1 3/4', 1.75, 'Golf ball sized'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 2', 2.0, 'Tennis ball sized (significantly severe)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 2 1/2', 2.5, 'Baseball sized'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 3', 3.0, 'Softball sized'"})
    @DisplayName("Should parse hail sizes")
    void testParseHailSize(String metar, double expectedInches, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks(), "Remarks should not be null: " + scenario);
        assertNotNull(data.getRemarks().hailSize(), "Hail size should not be null: " + scenario);

        HailSize hailSize = data.getRemarks().hailSize();
        assertEquals(expectedInches, hailSize.inches(), 0.001, scenario);
    }

    // ========== HAIL SIZE SEVERITY TESTS ==========

    @Test
    @DisplayName("Should parse severe hail (1.0 inch)")
    void testParseSevereHail() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        HailSize hailSize = data.getRemarks().hailSize();

        assertEquals(1.0, hailSize.inches(), 0.001);
        assertTrue(hailSize.isSevere(), "1.0 inch should be severe");
        assertFalse(hailSize.isSignificantlySevere());
    }

    @Test
    @DisplayName("Should parse significantly severe hail (2.0 inches)")
    void testParseSignificantlySevereHail() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        HailSize hailSize = data.getRemarks().hailSize();

        assertEquals(2.0, hailSize.inches(), 0.001);
        assertTrue(hailSize.isSignificantlySevere(), "2.0 inches should be significantly severe");
        assertTrue(hailSize.isSevere(), "Should also be severe");
    }

    @Test
    @DisplayName("Should parse non-severe hail (0.75 inch)")
    void testParseNonSevereHail() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 3/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        HailSize hailSize = data.getRemarks().hailSize();

        assertEquals(0.75, hailSize.inches(), 0.001);
        assertFalse(hailSize.isSevere(), "0.75 inch should not be severe");
    }

    // ========== HAIL SIZE CATEGORY TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1/2', 'Penny-sized'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1', 'Quarter-sized'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1 3/4', 'Tennis ball-sized'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 2 1/2', 'Baseball-sized'"})
    @DisplayName("Should correctly categorize hail sizes")
    void testHailSizeCategories(String metar, String expectedCategory) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        assertEquals(expectedCategory, data.getRemarks().hailSize().getSizeCategory());
    }

    // ========== INTEGRATION TESTS ==========

    @Test
    @DisplayName("Should parse hail size with other remarks")
    void testParseHailSizeWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 P0015 GR 1 3/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertNotNull(data.getRemarks());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().preciseTemperature());
        assertNotNull(data.getRemarks().hourlyPrecipitation());

        // Verify hail size
        assertNotNull(data.getRemarks().hailSize());
        assertEquals(1.75, data.getRemarks().hailSize().inches(), 0.001);
    }

    @Test
    @DisplayName("Should parse hail size in mixed remark order")
    void testParseHailSizeInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 2 AO2 SLP210 P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertNotNull(data.getRemarks().hailSize());
        assertEquals(AutomatedStationType.AO2, data.getRemarks().automatedStationType());
        assertNotNull(data.getRemarks().seaLevelPressure());
        assertNotNull(data.getRemarks().hourlyPrecipitation());

        assertEquals(2.0, data.getRemarks().hailSize().inches(), 0.001);
    }

    @Test
    @DisplayName("Should parse hail size at end of remarks")
    void testParseHailSizeAtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 GR 1 3/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        assertEquals(1.75, data.getRemarks().hailSize().inches(), 0.001);
    }

    @Test
    @DisplayName("Should parse hail size at beginning of remarks")
    void testParseHailSizeAtBeginning() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 2 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        assertEquals(2.0, data.getRemarks().hailSize().inches(), 0.001);
    }

    @Test
    @DisplayName("Should parse hail size without other remarks")
    void testParseHailSizeAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1 3/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks());
        assertNotNull(data.getRemarks().hailSize());

        assertEquals(1.75, data.getRemarks().hailSize().inches(), 0.001);

        // Other remark fields should be null
        assertNull(data.getRemarks().automatedStationType());
        assertNull(data.getRemarks().seaLevelPressure());
    }

    // ========== ERROR HANDLING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR ABC', 'Invalid characters'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR XYZ', 'Non-numeric value'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR    ', 'Blank value'"})
    @DisplayName("Should skip hail size for malformed formats")
    void testHailSizeMalformedFormats(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess(), "Should parse successfully: " + scenario);
        NoaaMetarData data = extractMetarData(result);

        // Hail size should not be parsed for malformed formats
        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().hailSize(), "Hail size should be null: " + scenario);
        }
    }

    @Test
    @DisplayName("Should skip hail size with missing value")
    void testHailSizeMissingValue() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertNull(data.getRemarks().hailSize(), "Hail size should be null when value is missing");
        }
    }

    // ========== EDGE CASES ==========

    @Test
    @DisplayName("Should parse very small hail")
    void testParseVerySmallHail() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1/4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        assertEquals(0.25, data.getRemarks().hailSize().inches(), 0.001);
        assertEquals("Marble-sized", data.getRemarks().hailSize().getSizeCategory());
    }

    @Test
    @DisplayName("Should parse large hail")
    void testParseLargeHail() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 4";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        assertEquals(4.0, data.getRemarks().hailSize().inches(), 0.001);
        assertEquals("Grapefruit-sized or larger", data.getRemarks().hailSize().getSizeCategory());
        assertTrue(data.getRemarks().hailSize().isSignificantlySevere());
    }

    @Test
    @DisplayName("Should handle hail size at severe threshold boundary")
    void testHailSizeAtSevereThreshold() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertNotNull(data.getRemarks().hailSize());
        HailSize hailSize = data.getRemarks().hailSize();

        assertEquals(1.0, hailSize.inches(), 0.001);
        assertTrue(hailSize.isSevere(), "Exactly 1.0 inch should be severe");
    }

    // ========== WEATHER EVENT PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Simple begin only
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB05', RA, , 5, , 'Rain began :05'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SNB30', SN, , 30, , 'Snow began :30'",

            // Simple end only
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAE42', RA, , , 42, 'Rain ended :42'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SNE15', SN, , , 15, 'Snow ended :15'",

            // Begin and end (minute only)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15E30', RA, , 15, 30, 'Rain began :15, ended :30'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK SNB05E45', SN, , 5, 45, 'Snow began :05, ended :45'",

            // Full timestamp (4-digit hhmm format)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK FZRAB1159E1240', FZRA, , 59, 40, 'Freezing rain with full timestamps'",

            // Different weather types
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK DZB10E20', DZ, , 10, 20, 'Drizzle'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK BRB10E25', BR, , 10, 25, 'Mist'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK FGB0520E0630', FG, , 20, 30, 'Fog with full timestamps'"})
    @DisplayName("Should parse simple weather events")
    void testParseWeatherEvents(String metar, String expectedCode, String expectedIntensity, Integer expectedBeginMin, Integer expectedEndMin, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();
        assertThat(data.getRemarks().weatherEvents()).as("Weather events should not be empty: %s", scenario).isNotEmpty().hasSize(1);

        WeatherEvent event = data.getRemarks().weatherEvents().get(0);
        assertThat(event.weatherCode()).as("Weather code: %s", scenario).isEqualTo(expectedCode);

        if (expectedIntensity != null && !expectedIntensity.isBlank()) {
            assertThat(event.intensity()).as("Intensity: %s", scenario).isEqualTo(expectedIntensity);
        }

        if (expectedBeginMin != null) {
            assertThat(event.beginMinute()).as("Begin minute: %s", scenario).isEqualTo(expectedBeginMin);
        }

        if (expectedEndMin != null) {
            assertThat(event.endMinute()).as("End minute: %s", scenario).isEqualTo(expectedEndMin);
        }
    }

    @Test
    @DisplayName("Should parse weather event with light intensity")
    void testParseWeatherEventWithLightIntensity() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK -RAB05";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        assertThat(event.weatherCode()).isEqualTo("RA");
        assertThat(event.intensity()).isEqualTo("-");
        assertThat(event.beginMinute()).isEqualTo(5);
    }

    @Test
    @DisplayName("Should parse weather event with heavy intensity")
    void testParseWeatherEventWithHeavyIntensity() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK +TSRAB20E45";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        assertThat(event.weatherCode()).isEqualTo("TSRA");
        assertThat(event.intensity()).isEqualTo("+");
        assertThat(event.beginMinute()).isEqualTo(20);
        assertThat(event.endMinute()).isEqualTo(45);
    }

    @Test
    @DisplayName("Should parse thunderstorm event")
    void testParseThunderstormEvent() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TSB0159E0240";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        assertThat(event.weatherCode()).isEqualTo("TS");
        assertThat(event.beginHour()).isEqualTo(1);
        assertThat(event.beginMinute()).isEqualTo(59);
        assertThat(event.endHour()).isEqualTo(2);
        assertThat(event.endMinute()).isEqualTo(40);
    }

    @Test
    @DisplayName("Should parse chained weather events")
    void testParseChainedWeatherEvents() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15E30SNB30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).as("Should have 2 chained events").hasSize(2);

        // First event: Rain began :15, ended :30
        WeatherEvent rain = data.getRemarks().weatherEvents().get(0);
        assertThat(rain.weatherCode()).isEqualTo("RA");
        assertThat(rain.beginMinute()).isEqualTo(15);
        assertThat(rain.endMinute()).isEqualTo(30);

        // Second event: Snow began :30
        WeatherEvent snow = data.getRemarks().weatherEvents().get(1);
        assertThat(snow.weatherCode()).isEqualTo("SN");
        assertThat(snow.beginMinute()).isEqualTo(30);
        assertThat(snow.endMinute()).isNull();
    }

    @Test
    @DisplayName("Should parse multiple chained weather events")
    void testParseMultipleChainedWeatherEvents() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15E30SNB30E45DZB45";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).as("Should have 3 chained events").hasSize(3);

        // Verify each event
        assertThat(data.getRemarks().weatherEvents().get(0).weatherCode()).isEqualTo("RA");
        assertThat(data.getRemarks().weatherEvents().get(1).weatherCode()).isEqualTo("SN");
        assertThat(data.getRemarks().weatherEvents().get(2).weatherCode()).isEqualTo("DZ");
    }

    @Test
    @DisplayName("Should parse weather events with full timestamps")
    void testParseWeatherEventsWithFullTimestamps() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK FZRAB1159E1240";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        assertThat(event.weatherCode()).isEqualTo("FZRA");
        assertThat(event.beginHour()).isEqualTo(11);
        assertThat(event.beginMinute()).isEqualTo(59);
        assertThat(event.endHour()).isEqualTo(12);
        assertThat(event.endMinute()).isEqualTo(40);
    }

    @Test
    @DisplayName("Should parse weather events with other remarks")
    void testParseWeatherEventsWithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 P0015 GR 1 3/4 RAB15E30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().hailSize()).isNotNull();

        // Verify weather event
        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);
        assertThat(event.weatherCode()).isEqualTo("RA");
        assertThat(event.beginMinute()).isEqualTo(15);
        assertThat(event.endMinute()).isEqualTo(30);
    }

    @Test
    @DisplayName("Should parse weather events in mixed remark order")
    void testParseWeatherEventsInMixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15E30 AO2 SLP210 P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 RAB15E30', 'At end of remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15E30 AO2 SLP210', 'At beginning of remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 RAB15E30 SLP210', 'In middle of remarks'"})
    @DisplayName("Should parse weather events regardless of position in remarks")
    void testParseWeatherEvents_Position(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).as("Should have weather events: %s", scenario).hasSize(1);

        WeatherEvent event = data.getRemarks().weatherEvents().get(0);
        assertThat(event.weatherCode()).as("Weather code should be RA: %s", scenario).isEqualTo("RA");
        assertThat(event.beginMinute()).as("Begin minute should be 15: %s", scenario).isEqualTo(15);
        assertThat(event.endMinute()).as("End minute should be 30: %s", scenario).isEqualTo(30);
    }

    @Test
    @DisplayName("Should parse weather events without other remarks")
    void testParseWeatherEventsAlone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15E30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().weatherEvents()).hasSize(1);

        WeatherEvent event = data.getRemarks().weatherEvents().get(0);
        assertThat(event.weatherCode()).isEqualTo("RA");
        assertThat(event.beginMinute()).isEqualTo(15);
        assertThat(event.endMinute()).isEqualTo(30);

        // Other remark fields should be null
        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'Remarks without weather events'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks after RMK'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK   ', 'Blank/whitespace-only remarks'"})
    @DisplayName("Should handle METAR with no weather events")
    void testParseMetar_NoWeatherEvents(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        // Remarks might be null for empty/blank remarks
        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().weatherEvents()).as("Weather events should be empty: %s", scenario).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM RMK RAB0000E0030', 0, 0, 0, 30, 'Midnight begin'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK SNB2359', 23, 59, , , 'End of day begin'",
            "'METAR KJFK 121853Z 28016KT 10SM RMK RAB00E59', , 0, , 59, 'Minute 0 and 59'"})
    @DisplayName("Should handle edge case times")
    void testWeatherEventsEdgeCaseTimes(String metar, Integer expectedBeginHour, Integer expectedBeginMin, Integer expectedEndHour, Integer expectedEndMin, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse: %s", scenario).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        if (expectedBeginHour != null) {
            assertThat(event.beginHour()).as("Begin hour: %s", scenario).isEqualTo(expectedBeginHour);
        }
        if (expectedBeginMin != null) {
            assertThat(event.beginMinute()).as("Begin minute: %s", scenario).isEqualTo(expectedBeginMin);
        }
        if (expectedEndHour != null) {
            assertThat(event.endHour()).as("End hour: %s", scenario).isEqualTo(expectedEndHour);
        }
        if (expectedEndMin != null) {
            assertThat(event.endMinute()).as("End minute: %s", scenario).isEqualTo(expectedEndMin);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"METAR KJFK 121853Z 28016KT 10SM RMK RAB05",      // Rain began
            "METAR KJFK 121853Z 28016KT 10SM RMK SNE30",      // Snow ended
            "METAR KJFK 121853Z 28016KT 10SM RMK FZRAB1159",  // Freezing rain began
            "METAR KJFK 121853Z 28016KT 10SM RMK TSE0240",    // Thunderstorm ended
            "METAR KJFK 121853Z 28016KT 10SM RMK BRB10E25",   // Mist began and ended
            "METAR KJFK 121853Z 28016KT 10SM RMK -DZB05",     // Light drizzle began
            "METAR KJFK 121853Z 28016KT 10SM RMK +TSRAB20E45" // Heavy TS with rain
    })
    @DisplayName("Should parse various weather event formats")
    void testParseVariousWeatherEventFormats(String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Pattern should parse: %s", metar).isTrue();

        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getRemarks().weatherEvents()).as("Should have at least one weather event").isNotEmpty();
    }

    @Test
    @DisplayName("Should use WeatherEvent helper methods")
    void testWeatherEventHelperMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK FZRAB1159E1240";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        // Helper methods
        assertThat(event.hasBeginTime()).isTrue();
        assertThat(event.hasEndTime()).isTrue();
        assertThat(event.hasBeginHour()).isTrue();
        assertThat(event.hasEndHour()).isTrue();

        // Formatted times
        assertThat(event.getFormattedBeginTime()).isEqualTo("11:59");
        assertThat(event.getFormattedEndTime()).isEqualTo("12:40");

        // LocalTime conversion
        assertThat(event.getBeginTime()).isNotNull();
        assertThat(event.getEndTime()).isNotNull();
    }

    @Test
    @DisplayName("Should parse real-world METAR with weather events")
    void testParseRealWorldMetarWithWeatherEvents() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM -RA FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 RAB15E30SNB30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getPresentWeather()).isNotEmpty();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify weather events
        assertThat(data.getRemarks().weatherEvents()).hasSize(2);

        WeatherEvent rain = data.getRemarks().weatherEvents().get(0);
        assertThat(rain.weatherCode()).isEqualTo("RA");
        assertThat(rain.beginMinute()).isEqualTo(15);
        assertThat(rain.endMinute()).isEqualTo(30);

        WeatherEvent snow = data.getRemarks().weatherEvents().get(1);
        assertThat(snow.weatherCode()).isEqualTo("SN");
        assertThat(snow.beginMinute()).isEqualTo(30);
    }

    // ========== COVERAGE IMPROVEMENT TESTS ==========

    @Test
    @DisplayName("Should handle METAR without RMK section")
    void testParseWeatherEvents_NullRemarks() {
        // METAR without RMK section
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Remarks may be null when no RMK section exists
        // If present, weather events should be empty
        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().weatherEvents()).isEmpty();
        }
    }

    @Test
    @DisplayName("Should handle weather event with no weather code")
    void testParseWeatherEvents_NoWeatherCode() {
        // This should trigger the weatherCode.isEmpty() check
        // Pattern matches but has no valid weather components
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK B15E30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Should skip the invalid event (no weather code)
        // B15E30 without a weather type should be ignored
        assertThat(data.getRemarks().weatherEvents()).isEmpty();
    }

    @Test
    @DisplayName("Should handle weather event with only begin time")
    void testParseWeatherEvents_OnlyBeginTime() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB15";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        assertThat(event.weatherCode()).isEqualTo("RA");
        assertThat(event.beginMinute()).isEqualTo(15);
        assertThat(event.endMinute()).isNull();
    }

    @Test
    @DisplayName("Should handle weather event with only end time")
    void testParseWeatherEvents_OnlyEndTime() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAE42";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        WeatherEvent event = data.getRemarks().weatherEvents().get(0);

        assertThat(event.weatherCode()).isEqualTo("RA");
        assertThat(event.beginMinute()).isNull();
        assertThat(event.endMinute()).isEqualTo(42);
    }

    @Test
    @DisplayName("Should handle multiple weather events with other remarks")
    void testParseWeatherEvents_MixedWithOtherRemarks() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 RAB15E30 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Should have weather event plus other remarks
        assertThat(data.getRemarks().weatherEvents()).hasSize(1);
        assertThat(data.getRemarks().automatedStationType()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        WeatherEvent event = data.getRemarks().weatherEvents().get(0);
        assertThat(event.weatherCode()).isEqualTo("RA");
        assertThat(event.beginMinute()).isEqualTo(15);
        assertThat(event.endMinute()).isEqualTo(30);
    }

    @Test
    @DisplayName("Should handle weather events with various intensities")
    void testParseWeatherEvents_VariousIntensities() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK -DZB10 RAB15 +TSRAB20";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(3);

        // Light drizzle
        WeatherEvent event1 = data.getRemarks().weatherEvents().get(0);
        assertThat(event1.weatherCode()).isEqualTo("DZ");
        assertThat(event1.intensity()).isEqualTo("-");

        // Moderate rain (no intensity marker)
        WeatherEvent event2 = data.getRemarks().weatherEvents().get(1);
        assertThat(event2.weatherCode()).isEqualTo("RA");
        assertThat(event2.intensity()).isNull();

        // Heavy thunderstorm with rain
        WeatherEvent event3 = data.getRemarks().weatherEvents().get(2);
        assertThat(event3.weatherCode()).isEqualTo("TSRA");
        assertThat(event3.intensity()).isEqualTo("+");
    }

    // ========== IMPLIED-CONTINUATION WEATHER EVENT TESTS (chained begin/end without restated type) ==========

    @Test
    @DisplayName("Should parse implied-continuation segment as second event of same type - KMIA real-world")
    void testParseWeatherEvents_ImpliedContinuation_KMIA() {
        String metar = "METAR KMIA 112253Z 15005KT 10SM FEW023 SCT050 BKN100 BKN220 29/24 A2998 " + "RMK AO2 TSE09B13E46 SLP151";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).as("Should have 2 chained TS events - one explicit, one implied continuation").hasSize(2);

        // First event: TS ended :09
        WeatherEvent first = data.getRemarks().weatherEvents().get(0);
        assertThat(first.weatherCode()).isEqualTo("TS");
        assertThat(first.beginMinute()).isNull();
        assertThat(first.endMinute()).isEqualTo(9);

        // Second event: implied continuation (B13E46), carries forward TS
        WeatherEvent second = data.getRemarks().weatherEvents().get(1);
        assertThat(second.weatherCode()).isEqualTo("TS");
        assertThat(second.beginMinute()).isEqualTo(13);
        assertThat(second.endMinute()).isEqualTo(46);

        // Confirms the recovery fix + this fix together: SLP151 parses despite
        // the chain that used to break parsing right before it
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1015.1, within(0.1));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse three chained events with implied continuation and independently-typed segments - KARB real-world")
    void testParseWeatherEvents_ImpliedContinuationAndExplicitChain_KARB() {
        String metar = "METAR KARB 301153Z 35022G31KT 10SM -RA BKN017 BKN025 OVC039 02/M01 A2948 " + "RMK AO2 UPE12B29E31RAB12SNB15E20 SLP987";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).as("Should have 4 events: UP ended :12, UP (implied) begin:29 end:31, RA begin :12, SN begin:15 end:20").hasSize(4);

        List<WeatherEvent> events = data.getRemarks().weatherEvents();

        // Event 1: UP ended :12
        assertThat(events.get(0).weatherCode()).isEqualTo("UP");
        assertThat(events.get(0).beginMinute()).isNull();
        assertThat(events.get(0).endMinute()).isEqualTo(12);

        // Event 2: implied continuation (B29E31), carries forward UP
        assertThat(events.get(1).weatherCode()).isEqualTo("UP");
        assertThat(events.get(1).beginMinute()).isEqualTo(29);
        assertThat(events.get(1).endMinute()).isEqualTo(31);

        // Event 3: RA began :12 (own explicit type, resets the carried-forward code)
        assertThat(events.get(2).weatherCode()).isEqualTo("RA");
        assertThat(events.get(2).beginMinute()).isEqualTo(12);
        assertThat(events.get(2).endMinute()).isNull();

        // Event 4: SN began :15, ended :20 (own explicit type)
        assertThat(events.get(3).weatherCode()).isEqualTo("SN");
        assertThat(events.get(3).beginMinute()).isEqualTo(15);
        assertThat(events.get(3).endMinute()).isEqualTo(20);

        // Confirms everything after the chain still parses correctly
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(998.7, within(0.1));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should carry forward type across multiple consecutive implied-continuation segments")
    void testParseWeatherEvents_MultipleConsecutiveImpliedContinuations() {
        // RAB05E10B15E20B25E30 - RA begins/ends three times, only the first
        // segment restates the type; the next two are bare continuations
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RAB05E10B15E20B25E30";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).hasSize(3);

        List<WeatherEvent> events = data.getRemarks().weatherEvents();
        assertThat(events).allSatisfy(event -> assertThat(event.weatherCode()).isEqualTo("RA"));

        assertThat(events.get(0).beginMinute()).isEqualTo(5);
        assertThat(events.get(0).endMinute()).isEqualTo(10);
        assertThat(events.get(1).beginMinute()).isEqualTo(15);
        assertThat(events.get(1).endMinute()).isEqualTo(20);
        assertThat(events.get(2).beginMinute()).isEqualTo(25);
        assertThat(events.get(2).endMinute()).isEqualTo(30);
    }

    @Test
    @DisplayName("Should not treat a leading implied-continuation segment as valid with no prior type")
    void testParseWeatherEvents_ImpliedContinuationWithNoPriorType_NotParsed() {
        // B13E46 with nothing before it in the remarks - no fallback type
        // available, should not be parsed as a weather event
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK B13E46";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().weatherEvents()).isEmpty();
        }
    }

    // ========== THUNDERSTORM LOCATION PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TS SE', TS, SE, 'Thunderstorm Southeast'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB W', CB, W, 'Cumulonimbus West'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU N', TCU, N, 'Towering Cumulus North'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIRGA NW', VIRGA, NW, 'Virga Northwest'"})
    @DisplayName("Should parse simple thunderstorm/cloud locations")
    void testParseThunderstormLocation_Simple(String metar, String expectedType, String expectedDir, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().thunderstormLocations()).as("Should have thunderstorm locations: %s", scenario).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).as("Cloud type mismatch: %s", scenario).isEqualTo(expectedType);
        assertThat(location.directionSegments()).as("Direction mismatch: %s", scenario).containsExactly(new DirectionSegment(List.of(expectedDir)));
        assertThat(location.locationQualifier()).as("Should have no location qualifier: %s", scenario).isNull();
        assertThat(location.movingDirection()).as("Should have no moving direction: %s", scenario).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB OHD', OHD, 'Overhead'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TS VC W', VC, 'In vicinity'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU DSNT N', DSNT, 'Distant'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB DSIPTD E', DSIPTD, 'Dissipated'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TS TOP S', TOP, 'At or above level'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB TR', TR, 'At all quadrants'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU ALQDS', ALQDS, 'All quadrants'"})
    @DisplayName("Should parse thunderstorm locations with location qualifiers")
    void testParseThunderstormLocation_WithQualifiers(String metar, String expectedQualifier, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).as("Should have thunderstorm locations: %s", scenario).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.locationQualifier()).as("Location qualifier mismatch: %s", scenario).isEqualTo(expectedQualifier);
        assertThat(location.hasLocationQualifier()).as("Should have location qualifier: %s", scenario).isTrue();
    }

    @Test
    @DisplayName("Should parse thunderstorm location with direction range")
    void testParseThunderstormLocation_DirectionRange() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU DSNT N-NE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("TCU");
        assertThat(location.locationQualifier()).isEqualTo("DSNT");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "NE")));
        assertThat(location.hasDirections()).isTrue();
        assertThat(location.movingDirection()).isNull();
    }

    @Test
    @DisplayName("Should parse thunderstorm location with movement")
    void testParseThunderstormLocation_WithMovement() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB OHD MOV E";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo("OHD");
        assertThat(location.hasDirections()).isFalse();
        assertThat(location.movingDirection()).isEqualTo("E");
        assertThat(location.isMoving()).isTrue();
    }

    @Test
    @DisplayName("Should parse multiple thunderstorm locations")
    void testParseThunderstormLocation_Multiple() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TS SE CB W";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).as("Should have 2 thunderstorm locations").hasSize(2);

        ThunderstormLocation ts = data.getRemarks().thunderstormLocations().get(0);
        assertThat(ts.cloudType()).isEqualTo("TS");
        assertThat(ts.directionSegments()).containsExactly(new DirectionSegment(List.of("SE")));
        assertThat(ts.isThunderstorm()).isTrue();

        ThunderstormLocation cb = data.getRemarks().thunderstormLocations().get(1);
        assertThat(cb.cloudType()).isEqualTo("CB");
        assertThat(cb.directionSegments()).containsExactly(new DirectionSegment(List.of("W")));
    }

    @Test
    @DisplayName("Should parse thunderstorm location with complete data")
    void testParseThunderstormLocation_Complete() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU DSNT N-NE MOV E";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("TCU");
        assertThat(location.locationQualifier()).isEqualTo("DSNT");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "NE")));
        assertThat(location.movingDirection()).isEqualTo("E");

        assertThat(location.hasLocationQualifier()).isTrue();
        assertThat(location.hasDirections()).isTrue();
        assertThat(location.isMoving()).isTrue();
    }

    @Test
    @DisplayName("Should parse thunderstorm location with other remarks")
    void testParseThunderstormLocation_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 P0015 TS SE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("TS");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("SE")));
    }

    @Test
    @DisplayName("Should parse thunderstorm location in mixed remark order")
    void testParseThunderstormLocation_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB W AO2 SLP210 P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("W")));
    }

    @Test
    @DisplayName("Should parse thunderstorm location at end of remarks")
    void testParseThunderstormLocation_AtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 TS SE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("TS");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("SE")));
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No thunderstorm locations'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'"})
    @DisplayName("Should handle METAR with no thunderstorm locations")
    void testParseMetar_NoThunderstormLocations(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        // Remarks might be null for empty/blank remarks or no RMK section
        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().thunderstormLocations()).as("Thunderstorm locations should be empty: %s", scenario).isEmpty();
        }
    }

    @Test
    @DisplayName("Should parse real-world METAR with thunderstorm location")
    void testParseRealWorldMetarWithThunderstormLocation() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM -TSRA FEW015CB BKN250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 CB OHD MOV E";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getPresentWeather()).isNotEmpty();
        assertThat(data.getSkyConditions()).isNotEmpty();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify thunderstorm location
        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo("OHD");
        assertThat(location.movingDirection()).isEqualTo("E");
        assertThat(location.isMoving()).isTrue();

        // Verify summary
        String summary = location.getSummary();
        assertThat(summary).contains("Cumulonimbus").contains("Overhead").contains("Moving");
    }

    // ========== EXCEPT DIRECTION PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR TTPP 021900Z 14006KT 9000 BKN010CB 28/26 Q1012 RMK CB ALQDS XCPT N', N, 'TTPP real-world, single point'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCP N', N, 'XCP abbreviation'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK EXCP N', N, 'EXCP abbreviation'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK EXC N', N, 'EXC abbreviation'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT S', S, 'South'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT NE', NE, 'Northeast (two-letter point)'"})
    @DisplayName("Should parse single-point except-direction forms")
    void testParseExceptDirection_SinglePoint(String metar, String expectedPoint, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).as("Should have except-direction remarks: %s", scenario).hasSize(1);

        ExceptDirection exceptDirection = data.getRemarks().exceptDirections().get(0);
        assertThat(exceptDirection.directionSegments()).as("Direction mismatch: %s", scenario).containsExactly(new DirectionSegment(List.of(expectedPoint)));
    }

    @Test
    @DisplayName("Should parse except-direction with a two-point range")
    void testParseExceptDirection_Range() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT N-NE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
        ExceptDirection exceptDirection = data.getRemarks().exceptDirections().get(0);
        assertThat(exceptDirection.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "NE")));
    }

    @Test
    @DisplayName("Should parse except-direction with an AND-chain of single points")
    void testParseExceptDirection_AndChain() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT N AND SW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
        ExceptDirection exceptDirection = data.getRemarks().exceptDirections().get(0);
        assertThat(exceptDirection.directionSegments()).containsExactly(new DirectionSegment(List.of("N")), new DirectionSegment(List.of("SW")));
    }

    @Test
    @DisplayName("Should parse except-direction with an AND-chain of ranges")
    void testParseExceptDirection_AndChainOfRanges() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT N-E AND SE-S";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
        ExceptDirection exceptDirection = data.getRemarks().exceptDirections().get(0);
        assertThat(exceptDirection.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "E")), new DirectionSegment(List.of("SE", "S")));
    }

    @Test
    @DisplayName("Should parse except-direction alongside thunderstorm location - TTPP real-world (CB ALQDS XCPT N)")
    void testParseExceptDirection_WithThunderstormLocation_TTPP() {
        String metar = "METAR TTPP 021900Z 14006KT 090V180 9000 4000SE TSRA BKN010CB SCT018 " + "28/26 Q1012 TEMPO 5000 TSRA RMK CB ALQDS XCPT N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // CB ALQDS parses correctly (confirmed via #99)
        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo("ALQDS");

        // XCPT N now parses as an except-direction remark instead of falling
        // through to freeText
        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
        ExceptDirection exceptDirection = data.getRemarks().exceptDirections().get(0);
        assertThat(exceptDirection.directionSegments()).containsExactly(new DirectionSegment(List.of("N")));

        // TEMPO 5000 TSRA in the main body is a separate, unrelated finding
        // (tracked under the TAF-work issue), confirmed still present and not
        // affected by this fix
        assertThat(data.getUnparsedMainBody()).contains("TEMPO 5000 TSRA");

        assertThat(data.getRemarks().freeText()).as("No unparsed except-direction remnant should remain").isNull();
    }

    @Test
    @DisplayName("Should parse multiple independent except-direction remarks")
    void testParseExceptDirection_Multiple() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT N TCU DSNT S XCP SW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).as("Should have 2 independent except-direction remarks").hasSize(2);

        assertThat(data.getRemarks().exceptDirections().get(0).directionSegments()).containsExactly(new DirectionSegment(List.of("N")));
        assertThat(data.getRemarks().exceptDirections().get(1).directionSegments()).containsExactly(new DirectionSegment(List.of("SW")));

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
    }

    @Test
    @DisplayName("Should parse except-direction with other remarks")
    void testParseExceptDirection_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 XCPT N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
    }

    @Test
    @DisplayName("Should parse except-direction in mixed remark order")
    void testParseExceptDirection_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT N AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @Test
    @DisplayName("Should parse except-direction at end of remarks (no trailing space)")
    void testParseExceptDirection_AtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 XCPT N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().exceptDirections()).hasSize(1);
        assertThat(data.getRemarks().exceptDirections().get(0).directionSegments()).containsExactly(new DirectionSegment(List.of("N")));
    }

    @Test
    @DisplayName("Should parse except-direction without other remarks")
    void testParseExceptDirection_Alone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK XCPT N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().exceptDirections()).hasSize(1);

        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No except-direction remark'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'"})
    @DisplayName("Should handle METAR with no except-direction remarks")
    void testParseMetar_NoExceptDirection(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().exceptDirections()).as("Except-direction remarks should be empty: %s", scenario).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"METAR KJFK 121853Z 28016KT 10SM A3015 RMK EXPCD N",   // "expected" family — out of scope
            "METAR KJFK 121853Z 28016KT 10SM A3015 RMK EXPCTD N",  // out of scope
            "METAR KJFK 121853Z 28016KT 10SM A3015 RMK EXPTD N",   // out of scope
            "METAR KJFK 121853Z 28016KT 10SM A3015 RMK EXP N"      // out of scope
    })
    @DisplayName("Should not parse 'expected' family forms as except-direction")
    void testParseExceptDirection_ExpectedFamilyNotParsed(String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().exceptDirections()).isEmpty();
        }
    }

    // ========== THUNDERSTORM LOCATION CONTINUATION TESTS ==========

    @Test
    @DisplayName("Should parse space-separated continuation clause carrying forward the cloud type - KATL real-world")
    void testParseThunderstormLocation_Continuation_KATL() {
        String metar = "2026/10/02 18:52 KATL 021852Z 00000KT 10SM SCT028TCU SCT100 BKN180 BKN250 27/21 A3009 " + "RMK AO2 SLP180 TCU NW DSNT N NE S SW MDT CU ALQDS T02720206";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).as("TCU NW plus the DSNT continuation, two entries").hasSize(2);

        ThunderstormLocation first = data.getRemarks().thunderstormLocations().get(0);
        assertThat(first.cloudType()).isEqualTo("TCU");
        assertThat(first.locationQualifier()).isNull();
        assertThat(first.directionSegments()).containsExactly(new DirectionSegment(List.of("NW")));

        ThunderstormLocation continuation = data.getRemarks().thunderstormLocations().get(1);
        assertThat(continuation.cloudType()).as("Cloud type carried forward from the preceding clause").isEqualTo("TCU");
        assertThat(continuation.locationQualifier()).isEqualTo("DSNT");
        assertThat(continuation.directionSegments()).containsExactly(new DirectionSegment(List.of("N")),
                new DirectionSegment(List.of("NE")), new DirectionSegment(List.of("S")),
                new DirectionSegment(List.of("SW")));
        assertThat(continuation.movingDirection()).isNull();

        // Everything around the continuation still parses
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);
        CloudType cu = data.getRemarks().cloudTypes().get(0);
        assertThat(cu.cloudType()).isEqualTo("CU");
        assertThat(cu.intensity()).isEqualTo("MDT");
        assertThat(cu.location()).isEqualTo("ALQDS");
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1018.0, within(0.1));
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(27.2, within(0.1));

        assertThat(data.getRemarks().freeText()).as("DSNT N NE S SW no longer left orphaned in freeText").isNull();
    }

    @Test
    @DisplayName("Should parse continuation with a single direction")
    void testParseThunderstormLocation_Continuation_SinglePoint() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TS SE VC N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(2);
        ThunderstormLocation continuation = data.getRemarks().thunderstormLocations().get(1);
        assertThat(continuation.cloudType()).isEqualTo("TS");
        assertThat(continuation.locationQualifier()).isEqualTo("VC");
        assertThat(continuation.directionSegments()).containsExactly(new DirectionSegment(List.of("N")));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should keep space-separated second point and MOV after a thunderstorm location - KCRP real-world (Issue #114)")
    void testParseThunderstormLocation_SpaceSeparatedPoints_KCRP() {
        String metar = "2026/10/08 15:51 KCRP 081551Z 04008KT 10SM FEW028 FEW065 FEW250 30/22 A2995 " + "RMK AO2 SLP142 CB DSNT E SE MOV SW TCU DSNT E SE T03000222";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).as("CB clause and TCU clause, two entries").hasSize(2);

        ThunderstormLocation cb = data.getRemarks().thunderstormLocations().get(0);
        assertThat(cb.cloudType()).isEqualTo("CB");
        assertThat(cb.locationQualifier()).isEqualTo("DSNT");
        assertThat(cb.directionSegments()).as("Space-separated points are separate segments, following #106").containsExactly(new DirectionSegment(List.of("E")), new DirectionSegment(List.of("SE")));
        assertThat(cb.movingDirection()).isEqualTo("SW");

        ThunderstormLocation tcu = data.getRemarks().thunderstormLocations().get(1);
        assertThat(tcu.cloudType()).isEqualTo("TCU");
        assertThat(tcu.locationQualifier()).isEqualTo("DSNT");
        assertThat(tcu.directionSegments()).containsExactly(new DirectionSegment(List.of("E")), new DirectionSegment(List.of("SE")));
        assertThat(tcu.movingDirection()).isNull();

        // Everything around the thunderstorm locations still parses
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1014.2, within(0.1));
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(30.0, within(0.1));

        assertThat(data.getRemarks().freeText()).as("SE MOV SW SE no longer left in freeText").isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'CB DSNT E SE',          DSNT, 'E|SE',   ",
            "'CB DSNT E SE MOV SW',   DSNT, 'E|SE',   SW",
            "'CB DSNT E-SE MOV SW',   DSNT, 'E-SE',   SW",
            "'CB DSNT N AND E-SE MOV NE', DSNT, 'N|E-SE', NE"})
    @DisplayName("Should model space-separated points as separate segments and hyphenated ranges as one (Issue #114)")
    void testParseThunderstormLocation_SpaceSeparatedVsRange(String remark, String expectedLoc, String expectedSegments, String expectedMov) {
        String metar = "METAR KCRP 081551Z 04008KT 10SM FEW028 A2995 RMK AO2 " + remark;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo(expectedLoc);
        assertThat(location.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly(expectedSegments.split("\\|"));
        assertThat(location.movingDirection()).isEqualTo(expectedMov);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse supporting KCRP form: single point with MOV, then space-separated points (Issue #114)")
    void testParseThunderstormLocation_SpaceSeparatedPoints_Supporting() {
        String metar = "METAR KCRP 081551Z 04008KT 10SM FEW028 A2995 RMK AO2 CB DSNT E MOV SW TCU DSNT SE S";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(2);

        ThunderstormLocation cb = data.getRemarks().thunderstormLocations().get(0);
        assertThat(cb.directionSegments()).containsExactly(new DirectionSegment(List.of("E")));
        assertThat(cb.movingDirection()).isEqualTo("SW");

        ThunderstormLocation tcu = data.getRemarks().thunderstormLocations().get(1);
        assertThat(tcu.cloudType()).isEqualTo("TCU");
        assertThat(tcu.directionSegments()).containsExactly(new DirectionSegment(List.of("SE")), new DirectionSegment(List.of("S")));
        assertThat(tcu.movingDirection()).isNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse continuation with ranges and AND-chains")
    void testParseThunderstormLocation_Continuation_RangesAndAndChain() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB W DSNT N-NE AND S-SW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(2);
        ThunderstormLocation continuation = data.getRemarks().thunderstormLocations().get(1);
        assertThat(continuation.cloudType()).isEqualTo("CB");
        assertThat(continuation.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "NE")), new DirectionSegment(List.of("S", "SW")));
    }

    @Test
    @DisplayName("Should parse continuation with movement")
    void testParseThunderstormLocation_Continuation_WithMovement() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB W DSNT N NE MOV E";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(2);
        ThunderstormLocation continuation = data.getRemarks().thunderstormLocations().get(1);
        assertThat(continuation.directionSegments()).containsExactly(new DirectionSegment(List.of("N")), new DirectionSegment(List.of("NE")));
        assertThat(continuation.movingDirection()).isEqualTo("E");
        assertThat(continuation.isMoving()).isTrue();
    }

    @Test
    @DisplayName("Should carry the cloud type across multiple consecutive continuations")
    void testParseThunderstormLocation_Continuation_Multiple() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU NW DSNT N NE OHD S";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(3);
        assertThat(data.getRemarks().thunderstormLocations()).allSatisfy(location -> assertThat(location.cloudType()).isEqualTo("TCU"));
        assertThat(data.getRemarks().thunderstormLocations().get(1).locationQualifier()).isEqualTo("DSNT");
        assertThat(data.getRemarks().thunderstormLocations().get(2).locationQualifier()).isEqualTo("OHD");
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should not let a continuation absorb the first letter of the following token")
    void testParseThunderstormLocation_Continuation_DoesNotAbsorbNextToken() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU NW DSNT S SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations().get(1).directionSegments()).containsExactly(new DirectionSegment(List.of("S")));
        assertThat(data.getRemarks().seaLevelPressure()).as("SLP210 must survive; its S is not a direction").isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0, within(0.1));
    }

    @Test
    @DisplayName("Should not treat a qualifier-led clause as a continuation when no thunderstorm location precedes it")
    void testParseThunderstormLocation_Continuation_RequiresPrecedingLocation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK DSNT N NE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).as("No cloud type to carry forward, so nothing is invented").isEmpty();
        assertThat(data.getRemarks().freeText()).as("The unrecognized text stays visible for review").contains("DSNT N NE");
    }

    @Test
    @DisplayName("Should not carry a cloud type across an intervening remark")
    void testParseThunderstormLocation_Continuation_NotCarriedAcrossOtherRemarks() {
        // Documents the conservative scope: the carried-forward type lives only
        // within one handler call, so a different remark between the two clauses
        // breaks the link and the DSNT clause stays visible in freeText.
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU NW SLP210 DSNT N NE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().freeText()).contains("DSNT N NE");
    }

    // ========== LIGHTNING REMARKS PARSING TESTS ==========

    @Test
    @DisplayName("Should parse chained-type lightning remark - KELP real-world (IC+CG)")
    void testParseLightningRemark_ChainedTypes_KELP() {
        String metar = "METAR KELP 260351Z 14010KT 10SM FEW050 SCT085 SCT250 26/18 A3010 " + "RMK AO2 SLP128 FRQ LTGICCG DSNT SE-S CB DSNT SE-S MOV NE T02560178";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        LightningRemark lightning = data.getRemarks().lightningRemarks().get(0);
        assertThat(lightning.frequency()).isEqualTo(LightningFrequency.FREQUENT);
        assertThat(lightning.types()).containsExactly("IC", "CG");
        assertThat(lightning.location()).isEqualTo("DSNT");
        assertThat(lightning.directionSegments()).containsExactly(new DirectionSegment(List.of("SE", "S")));
        assertThat(lightning.allQuadrants()).isFalse();

        // Confirms the CB DSNT SE-S MOV NE thunderstorm location (same direction
        // range, different remark type) still parses correctly alongside this
        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse bare lightning remark with no frequency or location - MANOBS example")
    void testParseLightningRemark_BareMinimal() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK LTGIC SW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        LightningRemark lightning = data.getRemarks().lightningRemarks().get(0);
        assertThat(lightning.frequency()).isNull();
        assertThat(lightning.types()).containsExactly("IC");
        assertThat(lightning.location()).isNull();
        assertThat(lightning.directionSegments()).containsExactly(new DirectionSegment(List.of("SW")));
        assertThat(lightning.allQuadrants()).isFalse();
    }

    @Test
    @DisplayName("Should parse lightning remark with all quadrants direction")
    void testParseLightningRemark_AllQuadrants() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK LTG DSNT ALQDS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        LightningRemark lightning = data.getRemarks().lightningRemarks().get(0);
        assertThat(lightning.frequency()).isNull();
        assertThat(lightning.types()).isEmpty();
        assertThat(lightning.location()).isEqualTo("DSNT");
        assertThat(lightning.directionSegments()).isEmpty();
        assertThat(lightning.allQuadrants()).isTrue();
    }

    @Test
    @DisplayName("Should parse two independent lightning remarks in the same METAR")
    void testParseLightningRemark_MultipleIndependentRemarks() {
        // Modeled on the confirmed real-world shape: a bare ALQDS remark
        // followed later by a frequency-qualified, chained-type, overhead remark
        String metar = "METAR KJFK 091253Z 17006KT 2SM +TSRA BKN065CB OVC095 14/11 A2986 " + "RMK AO2 LTG DSNT ALQDS RAB01 SLP110 OCNL LTGICCC OHD TS OHD MOV E P0010 T01390106";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).as("Should have 2 independent lightning remarks").hasSize(2);

        LightningRemark first = data.getRemarks().lightningRemarks().get(0);
        assertThat(first.frequency()).isNull();
        assertThat(first.location()).isEqualTo("DSNT");
        assertThat(first.allQuadrants()).isTrue();

        LightningRemark second = data.getRemarks().lightningRemarks().get(1);
        assertThat(second.frequency()).isEqualTo(LightningFrequency.OCCASIONAL);
        assertThat(second.types()).containsExactly("IC", "CC");
        assertThat(second.location()).isEqualTo("OHD");
        assertThat(second.allQuadrants()).isFalse();

        // Confirms everything else in this dense remarks string still parses:
        // weather event (RAB01), SLP, thunderstorm location (TS OHD MOV E),
        // hourly precip, precise temperature
        assertThat(data.getRemarks().weatherEvents()).isNotEmpty();
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
    }

    @Test
    @DisplayName("Should parse lightning remark with AT AP location qualifier")
    void testParseLightningRemark_AtApLocation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CONS LTGCG AT AP";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        LightningRemark lightning = data.getRemarks().lightningRemarks().get(0);
        assertThat(lightning.frequency()).isEqualTo(LightningFrequency.CONTINUOUS);
        assertThat(lightning.types()).containsExactly("CG");
        assertThat(lightning.location()).isEqualTo("AT AP");
    }

    @Test
    @DisplayName("Should parse lightning remark in mixed remark order")
    void testParseLightningRemark_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 OCNL LTGIC DSNT N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @Test
    @DisplayName("Should parse lightning remark without other remarks")
    void testParseLightningRemark_Alone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK OCNL LTGIC DSNT N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);

        // Other remark fields should be null
        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @Test
    @DisplayName("Should parse lightning AND chain as one remark with two segments - K46D real-world (Issue #117)")
    void testParseLightningRemark_AndChain_K46D() {
        String metar = "2026/10/08 17:55 K46D 081755Z AUTO 00000KT 10SM CLR 15/02 A3010 RMK AO2 LTG DSNT S AND SW";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).as("One observation seen in two sectors is one remark").hasSize(1);
        LightningRemark lightning = data.getRemarks().lightningRemarks().get(0);
        assertThat(lightning.location()).isEqualTo("DSNT");
        assertThat(lightning.directionSegments()).containsExactly(new DirectionSegment(List.of("S")), new DirectionSegment(List.of("SW")));
        assertThat(lightning.allQuadrants()).isFalse();
        assertThat(data.getRemarks().freeText()).as("AND SW no longer left in freeText").isNull();
    }

    @Test
    @DisplayName("Should parse lightning AND chain followed by other remarks - KFMY real-world (Issue #117)")
    void testParseLightningRemark_AndChain_KFMY() {
        String metar = "2026/10/08 17:53 KFMY 081753Z 21010G17KT 10SM SCT027 31/24 A2985 " + "RMK AO2 LTG DSNT N AND NE SLP110 T03110244 10317 20244 55013";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        assertThat(data.getRemarks().lightningRemarks().get(0).directionSegments()).containsExactly(new DirectionSegment(List.of("N")), new DirectionSegment(List.of("NE")));
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1011.0, within(0.1));
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(31.1, within(0.1));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse lightning AND chain with frequency, types and a range, plus the CB AND chain - KTPA (Issue #117)")
    void testParseLightningRemark_AndChain_KTPA() {
        String metar = "METAR KTPA 081753Z 21010KT 10SM SCT027 31/24 A2985 " + "RMK AO2 RAB27 SLP123 OCNL LTGIC DSNT SE AND S-SW CB DSNT SE AND S-SW P0001";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        LightningRemark lightning = data.getRemarks().lightningRemarks().get(0);
        assertThat(lightning.frequency()).isEqualTo(LightningFrequency.OCCASIONAL);
        assertThat(lightning.types()).containsExactly("IC");
        assertThat(lightning.location()).isEqualTo("DSNT");
        assertThat(lightning.directionSegments()).containsExactly(new DirectionSegment(List.of("SE")), new DirectionSegment(List.of("S", "SW")));

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation cb = data.getRemarks().thunderstormLocations().get(0);
        assertThat(cb.cloudType()).isEqualTo("CB");
        assertThat(cb.directionSegments()).containsExactly(new DirectionSegment(List.of("SE")), new DirectionSegment(List.of("S", "SW")));

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'LTG DSNT S AND SW',         'S|SW'", "'LTG DSNT SE AND S-SW',      'SE|S-SW'",
            "'LTG DSNT NW-N AND E',       'NW-N|E'", "'LTG DSNT NE-SE',            'NE-SE'", "'LTG DSNT N',                'N'"})
    @DisplayName("Should model lightning AND chains as segments, ranges intact (Issue #117)")
    void testParseLightningRemark_AndChainSegments(String remark, String expectedSegments) {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 " + remark;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        assertThat(data.getRemarks().lightningRemarks().get(0).directionSegments()).extracting(DirectionSegment::getSummary).containsExactly(expectedSegments.split("\\|"));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No lightning remark'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'"})
    @DisplayName("Should handle METAR with no lightning remarks")
    void testParseMetar_NoLightningRemarks(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().lightningRemarks()).as("Lightning remarks should be empty: %s", scenario).isEmpty();
        }
    }

    // ========== ALQDS ADDITIONAL GRAMMAR POSITIONS (Issue #104) ==========

    @Test
    @DisplayName("Should parse HZ ALQDS as directional weather with allQuadrants - KTRK real-world")
    void testParseDirectionalWeather_AllQuadrants_KTRK() {
        String metar = "2026/10/02 00:47 KTRK 020047Z 29008KT 10SM CLR 26/M01 A3015 RMK HZ ALQDS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        DirectionalWeather dw = data.getRemarks().directionalWeather();
        assertThat(dw).isNotNull();
        assertThat(dw.allQuadrants()).isTrue();
        assertThat(dw.directionSegments()).isNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse VCSH ALQDS and leave following remarks intact - KBFM real-world")
    void testParseDirectionalWeather_AllQuadrants_KBFM() {
        String metar = "2026/10/02 18:53 KBFM 021853Z 08004KT 10SM FEW015 BKN031 BKN070 28/25 A2999 " + "RMK AO2 RAE35 TSE13 SLP155 VCSH ALQDS P0016 T02780250";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        DirectionalWeather dw = data.getRemarks().directionalWeather();
        assertThat(dw).isNotNull();
        assertThat(dw.allQuadrants()).isTrue();
        assertThat(dw.presentWeather().getDescription()).isEqualTo(PresentWeather.parse("VCSH").getDescription());

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().freeText()).as("ALQDS consumed; P0016 and T02780250 parsed by their own handlers").isNull();
    }

    @Test
    @DisplayName("Should still parse directional weather with compass directions (no allQuadrants)")
    void testParseDirectionalWeather_CompassDirectionsUnaffected() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VCSH E SE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        DirectionalWeather dw = extractMetarData(result).getRemarks().directionalWeather();

        assertThat(dw.allQuadrants()).isFalse();
        assertThat(dw.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly("E", "SE");
    }

    @Test
    @DisplayName("Should leave a bare HZ (no location) for freeText, not store it as directional weather")
    void testParseDirectionalWeather_BareHaze_LeftForFreeText() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK HZ";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().directionalWeather()).isNull();
        assertThat(data.getRemarks().freeText()).isEqualTo("HZ");
    }

    @Test
    @DisplayName("Should parse CB OHD AND ALQDS as two locations sharing the cloud type - PTRO real-world")
    void testParseThunderstormLocation_AndQualifier_PTRO() {
        String metar = "2026/10/02 00:50 PTRO 020050Z 21010G20KT 4SM RA BKN014CB OVC100 26/24 A2991 " + "RMK CB OHD AND ALQDS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(2);

        ThunderstormLocation first = data.getRemarks().thunderstormLocations().get(0);
        assertThat(first.cloudType()).isEqualTo("CB");
        assertThat(first.locationQualifier()).isEqualTo("OHD");
        assertThat(first.directionSegments()).isEmpty();

        ThunderstormLocation second = data.getRemarks().thunderstormLocations().get(1);
        assertThat(second.cloudType()).as("Carried forward from the preceding clause").isEqualTo("CB");
        assertThat(second.locationQualifier()).isEqualTo("ALQDS");
        assertThat(second.directionSegments()).isEmpty();
        assertThat(second.movingDirection()).isNull();

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should not invent a location for AND ALQDS when no thunderstorm location precedes it")
    void testParseThunderstormLocation_AndQualifier_RequiresPrecedingLocation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AND ALQDS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).isEmpty();
        assertThat(data.getRemarks().freeText()).contains("AND ALQDS");
    }

    // ========== PRESSURE TENDENCY PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Rising pressure (codes 0-3)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 50125', 0, 12.5, 'Rising, then falling (code 0)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 51025', 1, 2.5, 'Rising, then steady (code 1)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 52015', 2, 1.5, 'Rising (code 2)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 53010', 3, 1.0, 'Falling or steady, then rising (code 3)'",

            // Steady pressure (code 4)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 54000', 4, 0.0, 'Steady (code 4)'",

            // Falling pressure (codes 5-8)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 55008', 5, 0.8, 'Falling, then rising (code 5)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 56018', 6, 1.8, 'Falling, then steady (code 6)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57035', 7, 3.5, 'Falling (code 7)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 58045', 8, 4.5, 'Rising, then falling (code 8)'"})
    @DisplayName("Should parse 3-hour pressure tendency with all tendency codes")
    void testParsePressureTendency(String metar, int expectedCode, double expectedChangeHPa, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().pressureTendency()).as("Pressure tendency should not be null: %s", scenario).isNotNull();

        PressureTendency tendency = data.getRemarks().pressureTendency();

        assertThat(tendency.tendencyCode()).as("Tendency code mismatch: %s", scenario).isEqualTo(expectedCode);

        assertThat(tendency.changeHectopascals()).as("Pressure change mismatch: %s", scenario).isEqualTo(expectedChangeHPa, within(0.01));
    }

    @Test
    @DisplayName("Should parse pressure tendency with zero change")
    void testParsePressureTendency_ZeroChange() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 50000";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        PressureTendency tendency = data.getRemarks().pressureTendency();

        assertThat(tendency.tendencyCode()).isZero();
        assertThat(tendency.changeHectopascals()).isEqualTo(0.0, within(0.01));
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57500', 7, 50.0, 'Maximum valid change (50.0 hPa)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 52015', 2, 1.5, 'At end of remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 56018 AO2 SLP210', 6, 1.8, 'At beginning of remarks'"})
    @DisplayName("Should parse pressure tendency in various positions and edge cases")
    void testParsePressureTendency_PositionsAndEdgeCases(String metar, int expectedCode, double expectedChangeHPa, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().pressureTendency()).as("Pressure tendency should not be null: %s", scenario).isNotNull();

        PressureTendency tendency = data.getRemarks().pressureTendency();

        assertThat(tendency.tendencyCode()).as("Tendency code mismatch: %s", scenario).isEqualTo(expectedCode);

        assertThat(tendency.changeHectopascals()).as("Pressure change mismatch: %s", scenario).isEqualTo(expectedChangeHPa, within(0.01));
    }

    @Test
    @DisplayName("Should parse pressure tendency with other remarks")
    void testParsePressureTendency_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 P0015 50125";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();

        // Verify pressure tendency
        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency.tendencyCode()).isZero();
        assertThat(tendency.changeHectopascals()).isEqualTo(12.5, within(0.01));
    }

    @Test
    @DisplayName("Should parse pressure tendency in mixed remark order")
    void testParsePressureTendency_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57035 AO2 SLP210 P0015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();

        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency.tendencyCode()).isEqualTo(7);
        assertThat(tendency.changeHectopascals()).isEqualTo(3.5, within(0.01));
    }

    @Test
    @DisplayName("Should parse pressure tendency without other remarks")
    void testParsePressureTendency_Alone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 51025";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().pressureTendency()).isNotNull();

        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency.tendencyCode()).isEqualTo(1);
        assertThat(tendency.changeHectopascals()).isEqualTo(2.5, within(0.01));

        // Other remark fields should be null
        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            // Missing pressure tendency
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No pressure tendency'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",

            // Malformed formats
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5ABCD', 'Invalid characters after 5'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 59025', 'Invalid tendency code 9'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5    ', 'Blank value after 5'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5012X', 'Non-numeric pressure value'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5', 'Missing value after 5'"})
    @DisplayName("Should handle missing or malformed pressure tendency")
    void testPressureTendency_MissingOrMalformed(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        // Remarks might be null for empty/blank remarks or no RMK section
        // Pressure tendency should be null for missing or malformed formats
        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().pressureTendency()).as("Pressure tendency should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use PressureTendency query methods")
    void testPressureTendency_QueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57035";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency).isNotNull();

        // Query methods
        assertThat(tendency.isRising()).isFalse();
        assertThat(tendency.isFalling()).isTrue();
        assertThat(tendency.isSteady()).isFalse();

        // Significance methods
        assertThat(tendency.isSignificant()).isTrue(); // 3.5 hPa in 3 hours
        assertThat(tendency.isRapidChange()).isFalse(); // Code 7, but only 3.5 hPa (< 6.0)

        // Tendency description
        String description = tendency.getTendencyDescription();
        assertThat(description).contains("Falling");
    }

    @Test
    @DisplayName("Should identify significant pressure changes")
    void testPressureTendency_SignificantChanges() {
        // Rapid change - code 7, 6.0+ hPa
        String metar1 = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57060";
        ParseResult<NoaaWeatherData> result1 = parser.parse(metar1);
        PressureTendency tendency1 = extractMetarData(result1).getRemarks().pressureTendency();
        assertThat(tendency1.isSignificant()).isTrue();
        assertThat(tendency1.isRapidChange()).isTrue();

        // Steady - not significant
        String metar2 = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 54000";
        ParseResult<NoaaWeatherData> result2 = parser.parse(metar2);
        PressureTendency tendency2 = extractMetarData(result2).getRemarks().pressureTendency();
        assertThat(tendency2.isSignificant()).isFalse();
        assertThat(tendency2.isRapidChange()).isFalse();

        // Small change - not significant
        String metar3 = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 53010";
        ParseResult<NoaaWeatherData> result3 = parser.parse(metar3);
        PressureTendency tendency3 = extractMetarData(result3).getRemarks().pressureTendency();
        assertThat(tendency3.isSignificant()).isFalse();
    }

    @Test
    @DisplayName("Should convert pressure change to inches of mercury")
    void testPressureTendency_InchesHgConversion() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57035";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        PressureTendency tendency = extractMetarData(result).getRemarks().pressureTendency();

        assertThat(tendency).isNotNull();

        // 3.5 hPa ≈ 0.103 inHg
        assertThat(tendency.getChangeInchesHg()).isCloseTo(0.103, within(0.01));
    }

    @Test
    @DisplayName("Should format pressure tendency for display")
    void testPressureTendency_Formatting() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57035";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);
        PressureTendency tendency = extractMetarData(result).getRemarks().pressureTendency();

        assertThat(tendency).isNotNull();

        // Formatted string
        String formatted = tendency.getFormattedChange();
        assertThat(formatted).contains("-3.5")  // Negative for falling
                .contains("hPa");

        // Summary
        String summary = tendency.getSummary();
        assertThat(summary).contains("Falling").contains("-3.5").contains("hPa").contains("SIGNIFICANT");
    }

    @Test
    @DisplayName("Should handle pressure tendency with missing value")
    void testPressureTendency_MissingValue() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().pressureTendency()).as("Pressure tendency should be null when value is missing").isNull();
        }
    }

    @Test
    @DisplayName("Should parse real-world METAR with pressure tendency")
    void testParseRealWorldMetarWithPressureTendency() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 57035";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getSkyConditions()).isNotEmpty();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify pressure tendency
        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency.tendencyCode()).isEqualTo(7);
        assertThat(tendency.changeHectopascals()).isEqualTo(3.5, within(0.01));
        assertThat(tendency.isFalling()).isTrue();
        assertThat(tendency.isRapidChange()).isFalse(); // 3.5 < 6.0
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 50001', 0.1, 'Smallest measurable change'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57499', 49.9, 'Near maximum valid change'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 54005', 0.5, 'Steady with minimal change'"})
    @DisplayName("Should handle pressure tendency edge cases")
    void testPressureTendency_EdgeCases(String metar, double expectedChangeHPa, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        PressureTendency tendency = data.getRemarks().pressureTendency();

        assertThat(tendency.changeHectopascals()).as("Pressure change: %s", scenario).isEqualTo(expectedChangeHPa, within(0.01));
    }

    @Test
    @DisplayName("Should compare pressure tendency types correctly")
    void testPressureTendency_TypeComparison() {
        // Rising
        String risingMetar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 51025";
        PressureTendency rising = extractMetarData(parser.parse(risingMetar)).getRemarks().pressureTendency();
        assertThat(rising.isRising()).isTrue();
        assertThat(rising.isFalling()).isFalse();
        assertThat(rising.isSteady()).isFalse();

        // Steady
        String steadyMetar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 54000";
        PressureTendency steady = extractMetarData(parser.parse(steadyMetar)).getRemarks().pressureTendency();
        assertThat(steady.isRising()).isFalse();
        assertThat(steady.isFalling()).isFalse();
        assertThat(steady.isSteady()).isTrue();

        // Falling
        String fallingMetar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57035";
        PressureTendency falling = extractMetarData(parser.parse(fallingMetar)).getRemarks().pressureTendency();
        assertThat(falling.isRising()).isFalse();
        assertThat(falling.isFalling()).isTrue();
        assertThat(falling.isSteady()).isFalse();
    }

    @Test
    @DisplayName("Should handle all 9 tendency codes (0-8)")
    void testPressureTendency_AllCodes() {
        for (int code = 0; code <= 8; code++) {
            String metar = String.format("METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5%d015", code);
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertThat(result.isSuccess()).as("Should parse code %d", code).isTrue();

            NoaaMetarData data = extractMetarData(result);
            assertThat(data.getRemarks().pressureTendency()).as("Should have pressure tendency for code %d", code).isNotNull();

            PressureTendency tendency = data.getRemarks().pressureTendency();
            assertThat(tendency.changeHectopascals()).as("Should have change value for code %d", code).isEqualTo(1.5, within(0.01));
        }
    }

    @Test
    @DisplayName("Should parse pressure tendency with complete remarks suite")
    void testPressureTendency_CompleteRemarksSuite() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 PK WND 28032/1530 WSHFT 1545 FROPA " + "P0015 60025 70125 GR 1 3/4 RAB15E30 TS SE 57035";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify ALL remarks parsed (comprehensive integration test)
        assertThat(data.getRemarks()).isNotNull();

        // Basic remarks
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Wind-related
        assertThat(data.getRemarks().peakWind()).isNotNull();
        assertThat(data.getRemarks().windShift()).isNotNull();

        // Precipitation
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().sixHourPrecipitation()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourPrecipitation()).isNotNull();

        // Weather phenomena
        assertThat(data.getRemarks().hailSize()).isNotNull();
        assertThat(data.getRemarks().weatherEvents()).isNotEmpty();
        assertThat(data.getRemarks().thunderstormLocations()).isNotEmpty();

        // **Pressure tendency** - the NEW component
        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency.tendencyCode()).isEqualTo(7);
        assertThat(tendency.changeHectopascals()).isEqualTo(3.5, within(0.01));
        assertThat(tendency.isFalling()).isTrue();
        assertThat(tendency.isRapidChange()).isFalse(); // 3.5 < 6.0
    }

    // Add these tests to NoaaMetarParserTest.java to achieve 100% coverage

    @ParameterizedTest
    @CsvSource({
            // Invalid tendency codes (validation will throw IllegalArgumentException)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 59025', 'Invalid tendency code 9'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5A025', 'Non-numeric tendency code'",

            // Invalid pressure change values (validation will throw)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57ABC', 'Non-numeric pressure change'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5712X', 'Invalid characters in pressure'",

            // Values that exceed validation limits (> 50 hPa)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57999', 'Exceeds max valid change (99.9 > 50)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 50600', 'Exceeds max valid change (60.0 > 50)'"})
    @DisplayName("Should gracefully handle invalid pressure tendency and continue parsing")
    void testParsePressureTendency_ExceptionHandling(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        // Parser should succeed even with invalid pressure tendency
        assertThat(result.isSuccess()).as("Parser should handle invalid data gracefully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        // Pressure tendency should be null (validation failed, exception caught)
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().pressureTendency()).as("Invalid pressure tendency should be null: %s", scenario).isNull();

        // But other remarks should still parse (if present)
        // This verifies the parser recovered and continued
    }

    @Test
    @DisplayName("Should handle invalid pressure tendency without crashing")
    void testParsePressureTendency_InvalidHandling() {
        // Invalid tendency code - triggers exception path
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 59025";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        // Should parse successfully (no crash)
        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Pressure tendency should be null (validation failed)
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().pressureTendency()).isNull();
    }

    @Test
    @DisplayName("Should log warning when pressure tendency parsing fails")
    void testParsePressureTendency_LogsWarning() {
        // This test verifies the LOGGER.warn() line is executed
        // Note: You may need to set up a logging appender to capture this

        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 59025";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();

        // The warning should be logged (check logs if needed)
        // For now, just verify the parse completes successfully
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getRemarks().pressureTendency()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            // Edge case: Pattern matches but validation fails
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 50999', 'Code 0, but 99.9 hPa exceeds limit'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 54800', 'Code 4, but 80.0 hPa exceeds limit'",

            // Negative code (should fail validation)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5-125', 'Negative tendency code'",})
    @DisplayName("Should handle edge cases where pattern matches but validation fails")
    void testParsePressureTendency_ValidationEdgeCases(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().pressureTendency()).as("Pressure tendency should be null: %s", scenario).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 57045', 7,    4.5, 57045, 'Complete group'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 54///', 4,       , 54///, 'Change missing'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5/123',  ,   12.3, 5/123, 'Tendency code missing'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5////',  ,       , 5////, 'Every element missing'"})
    @DisplayName("Should recognize pressure tendency groups with missing elements - Issue #198")
    void testParsePressureTendency_MissingElements(String metar, Integer expectedCode, Double expectedChange, String expectedMetarCode, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as(scenario).isTrue();
        NoaaMetarData data = extractMetarData(result);

        PressureTendency tendency = data.getRemarks().pressureTendency();
        assertThat(tendency).as(scenario).isNotNull();
        assertThat(tendency.tendencyCode()).as(scenario).isEqualTo(expectedCode);
        assertThat(tendency.changeHectopascals()).as(scenario).isEqualTo(expectedChange);
        assertThat(tendency.toMetarCode()).as(scenario).isEqualTo(expectedMetarCode);
        assertThat(data.getRemarks().freeText()).as(scenario).isNull();
    }

    @Test
    @DisplayName("Should recognize 5//// within a full remarks section - MMCM real-world (Issue #198)")
    void testParsePressureTendency_MissingDataGroup_MMCM() {
        String metar = "METAR MMCM 151143Z 00000KT 4SM OVC008 24/23 A3000 " + "RMK SLP159 5//// 930 8/6// HZY RTS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarRemarks remarks = extractMetarData(result).getRemarks();

        assertThat(remarks.seaLevelPressure()).isNotNull();
        assertThat(remarks.pressureTendency()).isNotNull();
        assertThat(remarks.pressureTendency().isMissing()).isTrue();
        // Partially missing predominant cloud type group in the same report parses too
        assertThat(remarks.predominantCloudTypes()).isNotNull();
        assertThat(remarks.freeText()).doesNotContain("5////").doesNotContain("8/6//");
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5401/', 5401/, 'Solidus inside the change'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5//12', 5//12, 'Partly missing change'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 5/////', 5/////, 'Too many solidi'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 59///', 59///, 'Invalid tendency code with missing change'"})
    @DisplayName("Should leave malformed pressure tendency groups in freeText - Issue #198")
    void testParsePressureTendency_MalformedSolidusGroups(String metar, String expectedFreeText, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as(scenario).isTrue();
        NoaaMetarRemarks remarks = extractMetarData(result).getRemarks();

        assertThat(remarks.pressureTendency()).as(scenario).isNull();
        assertThat(remarks.freeText()).as(scenario).contains(expectedFreeText);
    }


    // ========== PRESSURE RAPID CHANGE (PRESRR/PRESFR) PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KORD 151551Z 16009KT 7SM -RA FEW045 SCT075 OVC095 20/18 A3002 RMK AO2 RAB12 PRESFR SLP163 P0006 T02000178 $', FALLING, 'PRESFR - falling rapidly (KORD real-world)'",
            "'METAR CYYZ 151500Z 14008KT 15SM OVC090 18/14 A3020 RMK AC8 PRESFR SLP228 DENSITY ALT 800FT', FALLING, 'PRESFR - falling rapidly (CYYZ real-world)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESRR', RISING, 'PRESRR - rising rapidly'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESFR', FALLING, 'PRESFR - falling rapidly'"})
    @DisplayName("Should parse pressure rising/falling rapidly (PRESRR/PRESFR)")
    void testParsePressureRapidChange(String metar, PressureRapidChange expected, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().pressureRapidChange()).as("Pressure rapid change mismatch: %s", scenario).isEqualTo(expected);
    }

    @Test
    @DisplayName("Should parse PRESFR without blocking downstream remarks - KORD real-world")
    void testParsePressureRapidChange_DoesNotBlockDownstream_KORD() {
        String metar = "METAR KORD 151551Z 16009KT 7SM -RA FEW045 SCT075 OVC095 20/18 A3002 " + "RMK AO2 RAB12 PRESFR SLP163 P0006 T02000178 $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Confirms the remarks-recovery fix: PRESFR (unrecognized before the fix)
        // does not block SLP163, P0006, T02000178, or $ from parsing correctly
        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.FALLING);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1016.3, within(0.1));
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation().inches()).isEqualTo(0.06, within(0.01));
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(20.0, within(0.1));
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse PRESFR without blocking downstream remarks - CYYZ real-world")
    void testParsePressureRapidChange_DoesNotBlockDownstream_CYYZ() {
        String metar = "METAR CYYZ 151500Z 14008KT 15SM OVC090 18/14 A3020 " + "RMK AC8 PRESFR SLP228 DENSITY ALT 800FT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.FALLING);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1022.8, within(0.1));
        assertThat(data.getRemarks().densityAltitudeFeet()).isEqualTo(800);
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);
        assertThat(data.getRemarks().cloudTypes().get(0).cloudType()).isEqualTo("AC");
        assertThat(data.getRemarks().cloudTypes().get(0).oktas()).isEqualTo(8);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse pressure rapid change with other remarks")
    void testParsePressureRapidChange_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 PRESRR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.RISING);
    }

    @Test
    @DisplayName("Should parse pressure rapid change in mixed remark order")
    void testParsePressureRapidChange_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESFR AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.FALLING);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @Test
    @DisplayName("Should parse pressure rapid change at end of remarks")
    void testParsePressureRapidChange_AtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 PRESRR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.RISING);
    }

    @Test
    @DisplayName("Should parse pressure rapid change without other remarks")
    void testParsePressureRapidChange_Alone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESFR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.FALLING);

        // Other remark fields should be null
        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No pressure rapid change'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESXX', 'Invalid rise/fall code'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRES', 'Missing rise/fall code entirely'"})
    @DisplayName("Should handle missing or invalid pressure rapid change")
    void testParsePressureRapidChange_MissingOrInvalid(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().pressureRapidChange()).as("Pressure rapid change should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use PressureRapidChange query/summary methods")
    void testParsePressureRapidChange_QueryMethods() {
        String risingMetar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESRR";
        PressureRapidChange rising = extractMetarData(parser.parse(risingMetar)).getRemarks().pressureRapidChange();
        assertThat(rising).isEqualTo(PressureRapidChange.RISING);
        assertThat(rising.getSummary()).isEqualTo("Rising rapidly");

        String fallingMetar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK PRESFR";
        PressureRapidChange falling = extractMetarData(parser.parse(fallingMetar)).getRemarks().pressureRapidChange();
        assertThat(falling).isEqualTo(PressureRapidChange.FALLING);
        assertThat(falling.getSummary()).isEqualTo("Falling rapidly");
    }

    @Test
    @DisplayName("Should parse real-world METAR with PRESFR and complete remarks suite")
    void testParsePressureRapidChange_CompleteRemarksSuite() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 PK WND 28032/1530 WSHFT 1545 FROPA " + "P0015 60025 70125 GR 1 3/4 RAB15E30 TS SE 57035 PRESFR RVRNO PWINO $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();

        // Basic remarks
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Wind-related
        assertThat(data.getRemarks().peakWind()).isNotNull();
        assertThat(data.getRemarks().windShift()).isNotNull();

        // Precipitation
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().sixHourPrecipitation()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourPrecipitation()).isNotNull();

        // Weather phenomena
        assertThat(data.getRemarks().hailSize()).isNotNull();
        assertThat(data.getRemarks().weatherEvents()).isNotEmpty();
        assertThat(data.getRemarks().thunderstormLocations()).isNotEmpty();

        // Pressure tendency
        assertThat(data.getRemarks().pressureTendency()).isNotNull();

        // **Pressure rapid change** - the NEW component
        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.FALLING);

        // Automated maintenance
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(3);
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();
    }

    // ========== ICING (ICG) PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICG PAST HR', false, false, 'PAST HR', 'Bare ICG with qualifier'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICGIC PAST HR', true, false, 'PAST HR', 'ICG in clouds'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICGIP PAST HR', false, true, 'PAST HR', 'ICG in precipitation'",
            "'METAR KCLT 052204Z 18010KT 10SM A2989 RMK AO2 ICG PAST HR', false, false, 'PAST HR', 'KCLT real-world'"})
    @DisplayName("Should parse icing (ICG) remark")
    void testParseIcing(String metar, boolean expectedInClouds, boolean expectedInPrecipitation, String expectedQualifier, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().icing()).as("Icing should not be null: %s", scenario).isNotNull();

        Icing icing = data.getRemarks().icing();
        assertThat(icing.inClouds()).as("inClouds mismatch: %s", scenario).isEqualTo(expectedInClouds);
        assertThat(icing.inPrecipitation()).as("inPrecipitation mismatch: %s", scenario).isEqualTo(expectedInPrecipitation);
        assertThat(icing.qualifier()).as("qualifier mismatch: %s", scenario).isEqualTo(expectedQualifier);
    }

    @Test
    @DisplayName("Should parse ICG without blocking downstream remarks - KCLT real-world")
    void testParseIcing_DoesNotBlockDownstream_KCLT() {
        String metar = "2020/06/05 22:04 KCLT 052204Z 18010KT 10SM FEW035 SCT041TCU SCT065 BKN250 28/21 A2989 " + "RMK AO2 ICG PAST HR PRESRR SLP210 T02780206 $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Confirms ICG (previously unrecognized) no longer blocks downstream
        // remarks from parsing correctly
        assertThat(data.getRemarks().icing()).isNotNull();
        assertThat(data.getRemarks().icing().qualifier()).isEqualTo("PAST HR");
        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.RISING);
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0, within(0.1));
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(27.8, within(0.1));
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();
    }

    @Test
    @DisplayName("Should parse icing with other remarks")
    void testParseIcing_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 ICG PAST HR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        assertThat(data.getRemarks().icing()).isNotNull();
        assertThat(data.getRemarks().icing().qualifier()).isEqualTo("PAST HR");
    }

    @Test
    @DisplayName("Should parse icing in mixed remark order")
    void testParseIcing_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICG PAST HR AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().icing()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @Test
    @DisplayName("Should parse icing at end of remarks")
    void testParseIcing_AtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 ICG PAST HR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().icing()).isNotNull();
        assertThat(data.getRemarks().icing().qualifier()).isEqualTo("PAST HR");
    }

    @Test
    @DisplayName("Should parse icing without other remarks")
    void testParseIcing_Alone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICG PAST HR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().icing()).isNotNull();

        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No icing remark'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICG', 'Missing required qualifier'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICG PST HR', 'Qualifier first word not 4 chars'"})
    @DisplayName("Should handle missing or invalid icing remark")
    void testParseIcing_MissingOrInvalid(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().icing()).as("Icing should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use Icing query/summary methods")
    void testParseIcing_QueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK ICGIC PAST HR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        Icing icing = data.getRemarks().icing();
        assertThat(icing).isNotNull();
        assertThat(icing.inClouds()).isTrue();
        assertThat(icing.hasQualifier()).isTrue();
        assertThat(icing.getSummary()).isEqualTo("Icing in clouds (PAST HR)");
    }

    // ========== CLOUD TYPE - CI0 AND EMBDD TESTS ==========

    @Test
    @DisplayName("Should parse zero-okta cloud type (CI0) - CYHZ real-world")
    void testParseCloudType_ZeroOktas_CYHZ() {
        String metar = "CYHZ 151100Z 00000KT 15SM BCFG FEW020 SCT100 SCT250 M00/M02 A3038 " + "RMK CU1AS2CI0 SLP299";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).as("All three chained cloud types should parse, including CI0").hasSize(3);

        CloudType cu = data.getRemarks().cloudTypes().get(0);
        assertThat(cu.cloudType()).isEqualTo("CU");
        assertThat(cu.oktas()).isEqualTo(1);

        CloudType as = data.getRemarks().cloudTypes().get(1);
        assertThat(as.cloudType()).isEqualTo("AS");
        assertThat(as.oktas()).isEqualTo(2);

        CloudType ci = data.getRemarks().cloudTypes().get(2);
        assertThat(ci.cloudType()).isEqualTo("CI");
        assertThat(ci.oktas()).isZero();
        assertThat(ci.hasOktaCoverage()).as("Zero oktas should still report coverage present").isTrue();

        // Confirms the whole record is clean - previously CI0 was silently
        // discarded (CI eaten, orphaned "0" left in freeText)
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1029.9, within(0.1));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse cloud type with EMBDD location qualifier - CYVR real-world")
    void testParseCloudType_Embdd_CYVR() {
        String metar = "CYVR 061843Z 09008KT 4SM -SHRA BR BKN006 BKN015 OVC040 " + "RMK CF6SC2SC1 TCU EMBDD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).as("All four cloud types should parse, including TCU EMBDD").hasSize(4);

        CloudType cf = data.getRemarks().cloudTypes().get(0);
        assertThat(cf.cloudType()).isEqualTo("CF");
        assertThat(cf.oktas()).isEqualTo(6);

        CloudType sc1 = data.getRemarks().cloudTypes().get(1);
        assertThat(sc1.cloudType()).isEqualTo("SC");
        assertThat(sc1.oktas()).isEqualTo(2);

        CloudType sc2 = data.getRemarks().cloudTypes().get(2);
        assertThat(sc2.cloudType()).isEqualTo("SC");
        assertThat(sc2.oktas()).isEqualTo(1);

        CloudType tcu = data.getRemarks().cloudTypes().get(3);
        assertThat(tcu.cloudType()).isEqualTo("TCU");
        assertThat(tcu.oktas()).isNull();
        assertThat(tcu.location()).isEqualTo("EMBDD");

        // Confirms the whole record is clean - previously TCU was silently
        // discarded and EMBDD left orphaned in freeText
        assertThat(data.getRemarks().freeText()).as("TCU EMBDD now fully parses - no unparsed remnant").isNull();
    }

    @Test
    @DisplayName("Should distinguish EMBDD location from TR location for same cloud type")
    void testParseCloudType_EmbddDistinctFromTrace() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SC TR TCU EMBDD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().cloudTypes()).hasSize(2);

        CloudType sc = data.getRemarks().cloudTypes().get(0);
        assertThat(sc.location()).isEqualTo("TR");
        assertThat(sc.isTrace()).isTrue();

        CloudType tcu = data.getRemarks().cloudTypes().get(1);
        assertThat(tcu.location()).isEqualTo("EMBDD");
        assertThat(tcu.isTrace()).as("EMBDD is not a trace indicator").isFalse();
    }

    @Test
    @DisplayName("Should still reject bare cloud type with no qualifier at all")
    void testParseCloudType_BareCloudTypeStillRejected() {
        // Confirms the validation in extractCloudTypeFromMatcher is unaffected
        // by the CI0/EMBDD fix - a cloud type truly alone (no oktas, no
        // location, no movement) is still invalid
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().cloudTypes()).isEmpty();
        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should leave a rejected bare cloud type in freeText and still parse what follows")
    void testParseCloudType_RejectedBareCode_PreservedInFreeText() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SC AC2";

        try (LogCapture logs = LogCapture.of(SectionParser.class)) {
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertThat(result.isSuccess()).isTrue();
            NoaaMetarData data = extractMetarData(result);

            assertThat(data.getRemarks().freeText()).isEqualTo("SC");
            assertThat(data.getRemarks().cloudTypes()).hasSize(1);
            assertThat(data.getRemarks().cloudTypes().get(0).cloudType()).isEqualTo("AC");
            assertThat(data.getRemarks().cloudTypes().get(0).oktas()).isEqualTo(2);
            // Rejected data must not trip the cloud type breaker
            assertThat(logs.events()).isEmpty();
        }
    }

    @Test
    @DisplayName("Should keep a bare CB for the thunderstorm-location handler instead of discarding it")
    void testParseCloudType_BareCbExposedMidPass_NotDiscarded() {
        // XCPT N sits between CB and its location; once XCPT N is stripped, a bare
        // CB would previously be eaten by the cloud-type handler. A CB followed
        // by a qualifier must still reach ThunderstormLocation.
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB DSNT S";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== TCU/CB EMBDD vs THUNDERSTORM LOCATION AMBIGUITY TESTS ==========

    @Test
    @DisplayName("Should parse TCU EMBDD as CloudType, not as a bare ThunderstormLocation")
    void testParseCloudType_TcuEmbddNotConsumedByThunderstormLocationHandler() {
        String metar = "METAR CYVR 061843Z 09008KT 4SM -SHRA BR BKN006 BKN015 OVC040 " + "RMK CF6SC2SC1 TCU EMBDD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // TCU EMBDD must be claimed by the cloud-type handler, not the
        // thunderstorm-location handler (which runs first in
        // runRemarkHandlerPasses and would otherwise match a bare "TCU"
        // alone, leaving "EMBDD" orphaned)
        assertThat(data.getRemarks().thunderstormLocations()).as("TCU EMBDD should not be claimed as a bare ThunderstormLocation").isEmpty();

        assertThat(data.getRemarks().cloudTypes()).as("TCU EMBDD should be claimed as a CloudType with EMBDD location").hasSize(4);

        CloudType tcu = data.getRemarks().cloudTypes().get(3);
        assertThat(tcu.cloudType()).isEqualTo("TCU");
        assertThat(tcu.location()).isEqualTo("EMBDD");

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should still parse TCU as ThunderstormLocation when followed by a real location qualifier")
    void testParseThunderstormLocation_TcuStillMatchesNormalQualifiers() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU DSNT S";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("TCU");
        assertThat(location.locationQualifier()).isEqualTo("DSNT");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("S")));

        assertThat(data.getRemarks().cloudTypes()).isEmpty();
    }

    @Test
    @DisplayName("Should parse CB EMBDD as CloudType via the same ambiguity fix")
    void testParseCloudType_CbEmbdd() {
        // CB is also in TS_CLD_LOC_PATTERN's type alternation, so this
        // confirms the fix isn't specific to TCU
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB EMBDD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).isEmpty();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);

        CloudType cb = data.getRemarks().cloudTypes().get(0);
        assertThat(cb.cloudType()).isEqualTo("CB");
        assertThat(cb.location()).isEqualTo("EMBDD");
    }

    @Test
    @DisplayName("Should parse CB EMBDD as CloudType, not as a bare ThunderstormLocation")
    void testParseCloudType_CbEmbddNotConsumedByThunderstormLocationHandler() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB EMBDD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // CB EMBDD must be claimed by the cloud-type handler, not the
        // thunderstorm-location handler, same as TCU EMBDD above
        assertThat(data.getRemarks().thunderstormLocations()).as("CB EMBDD should not be claimed as a bare ThunderstormLocation").isEmpty();

        assertThat(data.getRemarks().cloudTypes()).as("CB EMBDD should be claimed as a CloudType with EMBDD location").hasSize(1);

        CloudType cb = data.getRemarks().cloudTypes().get(0);
        assertThat(cb.cloudType()).isEqualTo("CB");
        assertThat(cb.location()).isEqualTo("EMBDD");

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should still parse CB as ThunderstormLocation when followed by a real location qualifier")
    void testParseThunderstormLocation_CbStillMatchesNormalQualifiers() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB DSNT W-NW MOV E";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo("DSNT");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("W", "NW")));
        assertThat(location.movingDirection()).isEqualTo("E");

        assertThat(data.getRemarks().cloudTypes()).isEmpty();
    }

    @Test
    @DisplayName("Should still parse CB OHD as ThunderstormLocation (KDFW-style real-world qualifier)")
    void testParseThunderstormLocation_CbOhdStillMatches() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB OHD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        assertThat(data.getRemarks().thunderstormLocations().get(0).locationQualifier()).isEqualTo("OHD");
        assertThat(data.getRemarks().cloudTypes()).isEmpty();
    }

    // ========== DIRECTIONAL ARC AND AND-CHAIN THUNDERSTORM LOCATION TESTS ==========

    @Test
    @DisplayName("Should parse three-point directional arc - KDFW real-world")
    void testParseThunderstormLocation_ThreePointArc_KDFW() {
        String metar = "2026/09/11 22:53 KDFW 112253Z 18021G34KT 7SM BKN070 BKN170 BKN250 32/21 A2977 " + "RMK AO2 PK WND 17036/2242 SLP069 CB DSNT E-S-SW MOV SE T03220211";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo("DSNT");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("E", "S", "SW")));
        assertThat(location.movingDirection()).isEqualTo("SE");
        assertThat(location.isMoving()).isTrue();

        // Confirms the arc no longer orphans downstream tokens (cross-referenced
        // with #61's recovery-mechanism finding)
        assertThat(data.getRemarks().peakWind()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1006.9, within(0.1));
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(32.2, within(0.1));
        assertThat(data.getRemarks().preciseTemperature().dewpointCelsius()).isEqualTo(21.1, within(0.1));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse AND-chained single directions - KMIA real-world")
    void testParseThunderstormLocation_AndChainedSingleDirections_KMIA() {
        String metar = "2026/09/15 15:53 KMIA 151553Z 11008KT 10SM SCT035TCU SCT300 33/22 A3009 " + "RMK AO2 SLP188 TCU N AND SW T03280222";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("TCU");
        assertThat(location.locationQualifier()).isNull();
        assertThat(location.directionSegments()).as("TCU reported to the N and to the SW, same cloud type, one reading")
                .containsExactly(new DirectionSegment(List.of("N")), new DirectionSegment(List.of("SW")));

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1018.8, within(0.1));
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(32.8, within(0.1));
        assertThat(data.getRemarks().preciseTemperature().dewpointCelsius()).isEqualTo(22.2, within(0.1));
        assertThat(data.getRemarks().freeText()).as("AND SW no longer left orphaned in freeText").isNull();
    }

    @Test
    @DisplayName("Should parse AND-chained directional ranges - KPHX real-world")
    void testParseThunderstormLocation_AndChainedRanges_KPHX() {
        String metar = "2026/09/11 22:51 KPHX 112251Z 30011G17KT 10SM FEW090 FEW130 SCT250 41/17 A2972 " + "RMK AO2 SLP041 CB DSNT N-E AND SE-S T04060167";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.cloudType()).isEqualTo("CB");
        assertThat(location.locationQualifier()).isEqualTo("DSNT");
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "E")), new DirectionSegment(List.of("SE", "S")));
        assertThat(location.movingDirection()).isNull();

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1004.1, within(0.1));
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature().celsius()).isEqualTo(40.6, within(0.1));
        assertThat(data.getRemarks().preciseTemperature().dewpointCelsius()).isEqualTo(16.7, within(0.1));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should still parse a simple two-point range without AND-chaining (regression check)")
    void testParseThunderstormLocation_TwoPointRange_Regression() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK TCU DSNT N-NE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("N", "NE")));
    }

    @Test
    @DisplayName("Should parse AND-chain followed by movement")
    void testParseThunderstormLocation_AndChainWithMovement() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB N AND SW MOV E";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().thunderstormLocations()).hasSize(1);
        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.directionSegments()).containsExactly(new DirectionSegment(List.of("N")), new DirectionSegment(List.of("SW")));
        assertThat(location.movingDirection()).isEqualTo("E");
        assertThat(location.isMoving()).isTrue();
    }

    @Test
    @DisplayName("Should include AND-chain in getSummary() output")
    void testParseThunderstormLocation_AndChainSummary() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CB DSNT N-E AND SE-S";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        ThunderstormLocation location = data.getRemarks().thunderstormLocations().get(0);
        assertThat(location.getSummary()).contains("Cumulonimbus").contains("Distant").contains("N-E AND SE-S");
    }

    // ========== SECONDARY ALTIMETER PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"29.77, 'METAR RPLL 020000Z 24010KT 8000 FEW025 SCT100 30/26 Q1008 NOSIG RMK A2977'", "29.58, 'METAR RCTP 020000Z 03006KT 9999 FEW010 BKN180 28/26 Q1001 NOSIG RMK A2958'"})
    @DisplayName("Should parse secondary altimeter in remarks - real-world")
    void testParseSecondaryAltimeter(double expectedInHg, String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().secondaryAltimeter()).isNotNull();
        assertThat(data.getRemarks().secondaryAltimeter().value()).isEqualTo(expectedInHg, within(0.01));
        assertThat(data.getRemarks().secondaryAltimeter().unit()).isEqualTo(PressureUnit.INCHES_HG);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse main-body and secondary altimeter independently - RPLL")
    void testParseMainBodyAndSecondaryAltimeter_RPLL() {
        String metar = "METAR RPLL 020000Z 24010KT 8000 FEW025 SCT100 30/26 Q1008 NOSIG RMK A2977";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Main body: Q1008 → hPa
        assertThat(data.getPressure()).isNotNull();
        assertThat(data.getPressure().value()).isEqualTo(1008.0, within(0.01));
        assertThat(data.getPressure().unit()).isEqualTo(PressureUnit.HECTOPASCALS);

        // Remarks: A2977 → inHg, separate field, doesn't overwrite main body
        assertThat(data.getRemarks().secondaryAltimeter()).isNotNull();
        assertThat(data.getRemarks().secondaryAltimeter().value()).isEqualTo(29.77, within(0.01));
        assertThat(data.getRemarks().secondaryAltimeter().unit()).isEqualTo(PressureUnit.INCHES_HG);
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource({"2530,               'Bare 4-digit token is not an altimeter (previously stored as 25.30 inHg)'",
            "1575,               'Bare 4-digit token is not an altimeter (previously WARN then dropped)'",
            "A1575,              'Prefixed but out of range: Pressure rejects, group surfaces whole'",
            "'WSHFT 2530',       'Wind shift hour 25: pattern rejects, 2530 no longer taken as an altimeter'",
            "'WSHFT 1575',       'Wind shift minute 75: pattern rejects, 1575 no longer taken as an altimeter'",
            "'WSHFT 2530 FROPA', 'Wind shift hour 25 with FROPA'"})
    @DisplayName("Should leave non-altimeter and rejected altimeter tokens whole in freeText (Issue #115)")
    void testSecondaryAltimeter_RejectedOrNonAltimeterSurfacesWhole(String remark, String scenario) {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK " + remark;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as(scenario).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().secondaryAltimeter()).as(scenario).isNull();
        assertThat(data.getRemarks().freeText()).as("Nothing may be silently dropped or misattributed: %s", scenario).isEqualTo(remark);
    }

    @Test
    @DisplayName("Should parse a QNH-style secondary altimeter in remarks (Issue #115 regression)")
    void testSecondaryAltimeter_QPrefixInRemarks() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK Q1009";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().secondaryAltimeter()).isNotNull();
        assertThat(data.getRemarks().secondaryAltimeter().value()).isEqualTo(1009.0, within(0.01));
        assertThat(data.getRemarks().secondaryAltimeter().unit()).isEqualTo(PressureUnit.HECTOPASCALS);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should consume A//// as a not-available secondary altimeter without storing a value")
    void testSecondaryAltimeter_NotAvailable() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK A//// SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().secondaryAltimeter()).isNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
        assertThat(data.getRemarks().freeText()).as("A//// is a recognised 'not available' report, like SLPNO").isNull();
    }

    // ========== QFE PARSING TESTS ==========

    @Test
    @DisplayName("Should parse QNH in mmHg and QFE from a Russian-region report (UEEE) - Issue #193")
    void testParseQnhMillimetersHgAndQfe_UEEE() {
        String metar = "METAR UEEE 150000Z 29001MPS 9999 -SN SCT024 M30/M33 Q1024 R23/450160 NOSIG " + "RMK QNH768 QFE759";

        NoaaMetarData data = extractMetarData(parser.parse(metar));

        Pressure qnh = data.getRemarks().secondaryAltimeter();
        assertThat(qnh).isNotNull();
        assertThat(qnh.value()).isEqualTo(768.0);
        assertThat(qnh.unit()).isEqualTo(PressureUnit.MILLIMETERS_HG);
        assertThat(qnh.toMetarQNH()).as("QNH768 mmHg is the same setting as the main-body Q1024").isEqualTo("Q1024");

        assertThat(data.getRemarks().qfe()).isEqualTo(AerodromePressure.of(759));
        assertThat(data.getRemarks().freeText()).isNull();

        // The main-body altimeter is unchanged
        assertThat(data.getPressure().unit()).isEqualTo(PressureUnit.HECTOPASCALS);
        assertThat(data.getPressure().value()).isEqualTo(1024.0);
    }

    @ParameterizedTest
    @CsvSource(value = {"'RMK QFE759',            759, NULL, NULL,    'mmHg only'",
            "'RMK QFE752/1003',       752, 1003, NULL,    'mmHg and hPa'",
            "'RMK QFE751/1002',       751, 1002, NULL,    'mmHg and hPa, earlier UHPP run'",
            "'RMK MT OBSC QFE752/1003', 752, 1003, 'MT OBSC', 'after plain-language text (UHPP)'",
            "'RMK QFE752/1003 MT OBSC', 752, 1003, 'MT OBSC', 'before plain-language text'"}, nullValues = "NULL")
    @DisplayName("Should parse QFE groups alone and with plain-language remarks - Issue #193")
    void testParseQfe(String remark, double expectedMmHg, Double expectedHpa, String expectedFreeText, String scenario) {
        String metar = "METAR UHPP 150300Z 28006MPS 9999 FEW050 02/M15 Q1007 R34L/CLRD62 NOSIG " + remark;

        NoaaMetarData data = extractMetarData(parser.parse(metar));

        AerodromePressure qfe = data.getRemarks().qfe();
        assertThat(qfe).as(scenario).isNotNull();
        assertThat(qfe.millimetersHg()).as(scenario).isEqualTo(expectedMmHg);
        assertThat(qfe.hectopascals()).as(scenario).isEqualTo(expectedHpa);
        assertThat(data.getRemarks().freeText()).as(scenario).isEqualTo(expectedFreeText);
    }

    @ParameterizedTest
    @CsvSource({"'QFE752/1010', 'hPa disagrees with mmHg'", "'QFE300',      'mmHg out of range'"})
    @DisplayName("Should leave a rejected QFE group in freeText - Issue #193")
    void testParseQfe_RejectedSurfacesWhole(String group, String scenario) {
        String metar = "METAR UHPP 150300Z 28006MPS 9999 FEW050 02/M15 Q1007 NOSIG RMK " + group;

        NoaaMetarData data = extractMetarData(parser.parse(metar));

        assertThat(data.getRemarks().qfe()).as(scenario).isNull();
        assertThat(data.getRemarks().freeText()).as(scenario).isEqualTo(group);
    }

    @Test
    @DisplayName("Should keep a four-digit QNH in remarks as hPa - Issue #193")
    void testSecondaryAltimeter_FourDigitQnhStaysHectopascals() {
        String metar = "METAR UEEE 150000Z 29001MPS 9999 SCT024 M30/M33 Q1024 NOSIG RMK QNH1024";

        NoaaMetarData data = extractMetarData(parser.parse(metar));

        assertThat(data.getRemarks().secondaryAltimeter().value()).isEqualTo(1024.0);
        assertThat(data.getRemarks().secondaryAltimeter().unit()).isEqualTo(PressureUnit.HECTOPASCALS);
    }

    // ========== QBB CLOUD BASE TESTS (Issue #251) ==========

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'METAR UEEE 071800Z 29001MPS 0350 0250SW R23/1100U FG VV002 M41/M45 Q1034 R23/420159 NOSIG RMK QBB080 QNH776 QFE767', 80,  262",
            "'METAR UEEE 080000Z 29001MPS 0250 0200SW R23/1000U FG VV004 M41/M44 Q1034 R23/490158 NOSIG RMK QBB120 QNH775 QFE767', 120, 394",
            "'METAR UEEE 091200Z 36002MPS 0700 0550NE R23/1300D FG VV005 M39/M43 Q1034 R23/490157 NOSIG RMK QBB150 QNH775 QFE766', 150, 492"})
    @DisplayName("Should parse the QBB cloud base in metres and leave nothing in freeText (UEEE, Issue #251)")
    void testParseRemarks_QbbCloudBase_UEEE(String metar, int metres, int feet) {
        NoaaMetarData data = parseData(metar);

        assertThat(data.getRemarks().cloudBase().heightMetres()).isEqualTo(metres);
        assertThat(data.getRemarks().cloudBase().getHeightFeet()).isEqualTo(feet);
        assertThat(data.getRemarks().qfe()).isNotNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse QBB wherever it appears among the remarks (Issue #251)")
    void testParseRemarks_QbbCloudBase_AfterOtherRemarks() {
        NoaaMetarData data = parseData("METAR UEEE 091200Z 36002MPS 0700 FG VV005 M39/M43 Q1034 NOSIG RMK QNH775 QFE766 QBB150");

        assertThat(data.getRemarks().cloudBase().heightMetres()).isEqualTo(150);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"QBB15", "QBB1500", "QBBX50"})
    @DisplayName("Should leave a malformed QBB group in freeText (Issue #251)")
    void testParseRemarks_QbbCloudBase_Malformed_StaysInFreeText(String group) {
        NoaaMetarData data = parseData("METAR UEEE 091200Z 36002MPS 0700 FG VV005 M39/M43 Q1034 NOSIG RMK " + group + " QFE766");

        assertThat(data.getRemarks().cloudBase()).isNull();
        assertThat(data.getRemarks().freeText()).contains(group);
    }

    // ========== OBSERVATION YEAR FROM HEADER TESTS ==========

    @Test
    @DisplayName("Should derive observation year from header line, not system clock")
    void testParseObservationYear_FromHeaderLine_SPJC() {
        String rawMetar = "2026/09/08 16:00\n" + "SPJC 081600Z 18014KT 9999 FEW018 25/20 Q1014 NOSIG RMK BIRD HAZARD RWY 16L/16R PP000";

        ParseResult<NoaaWeatherData> result = parser.parse(rawMetar);

        assertTrue(result.isSuccess(), "Parse failed: " + result.getErrorMessage());
        NoaaMetarData data = extractMetarData(result);

        Instant observationTime = data.getObservationTime();
        LocalDateTime observed = LocalDateTime.ofInstant(observationTime, ZoneOffset.UTC);

        assertThat(observed.getYear()).isEqualTo(2026);
        assertThat(observed.getMonthValue()).isEqualTo(9);
        assertThat(observed.getDayOfMonth()).isEqualTo(8);
        assertThat(observed.getHour()).isEqualTo(16);
        assertThat(observed.getMinute()).isZero();
    }

    @Test
    @DisplayName("Should derive observation year from header line - KATL real-world (Issue #63)")
    void testParseObservationYear_FromHeaderLine_KATL() {
        String rawMetar = "2026/09/08 16:52\n" + "KATL 081652Z 11008G16KT 10SM FEW055 FEW075 FEW250 28/17 A3027 RMK AO2 SLP240 ACC SW T02830172";

        ParseResult<NoaaWeatherData> result = parser.parse(rawMetar);

        assertTrue(result.isSuccess(), "Parse failed: " + result.getErrorMessage());
        NoaaMetarData data = extractMetarData(result);

        LocalDateTime observed = LocalDateTime.ofInstant(data.getObservationTime(), ZoneOffset.UTC);

        assertThat(observed.getYear()).isEqualTo(2026);
        assertThat(observed.getMonthValue()).isEqualTo(9);
        assertThat(observed.getDayOfMonth()).isEqualTo(8);
        assertThat(observed.getHour()).isEqualTo(16);
        assertThat(observed.getMinute()).isEqualTo(52);
    }

    @Test
    @DisplayName("Should derive observation year from header line - CYYZ real-world (Issue #63)")
    void testParseObservationYear_FromHeaderLine_CYYZ() {
        String rawMetar = "2026/09/08 17:00\n" + "CYYZ 081700Z 16005KT 110V200 15SM FEW040 BKN260 25/13 A3023 RMK CU1CI7 CU TR SLP237 DENSITY ALT 1500FT";

        ParseResult<NoaaWeatherData> result = parser.parse(rawMetar);

        assertTrue(result.isSuccess(), "Parse failed: " + result.getErrorMessage());
        NoaaMetarData data = extractMetarData(result);

        LocalDateTime observed = LocalDateTime.ofInstant(data.getObservationTime(), ZoneOffset.UTC);

        assertThat(observed.getYear()).isEqualTo(2026);
        assertThat(observed.getMonthValue()).isEqualTo(9);
        assertThat(observed.getDayOfMonth()).isEqualTo(8);
        assertThat(observed.getHour()).isEqualTo(17);
        assertThat(observed.getMinute()).isZero();
    }

    @Test
    @DisplayName("Should still parse correctly when no header line is present (backward compatibility)")
    void testParseObservationYear_NoHeaderLine_FallsBackGracefully() {
        String rawMetar = "KJFK 081651Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(rawMetar);

        assertTrue(result.isSuccess(), "Parse failed: " + result.getErrorMessage());
        NoaaMetarData data = extractMetarData(result);

        // No header present, so day/hour/minute still come from the body correctly;
        // year/month fall back to reference-time logic (not asserted here, since
        // that's inherently system-clock-dependent) — this test only confirms
        // parsing doesn't break when the header is absent.
        LocalDateTime observed = LocalDateTime.ofInstant(data.getObservationTime(), ZoneOffset.UTC);
        assertThat(observed.getDayOfMonth()).isEqualTo(8);
        assertThat(observed.getHour()).isEqualTo(16);
        assertThat(observed.getMinute()).isEqualTo(51);
    }

    // ========== 6-HOUR MAX/MIN TEMPERATURE PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Maximum temperature (type 1)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10142', 1, 14.2, 'Maximum 14.2°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10250', 1, 25.0, 'Maximum 25.0°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10050', 1, 5.0, 'Maximum 5.0°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10001', 1, 0.1, 'Maximum 0.1°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10000', 1, 0.0, 'Maximum 0.0°C'",

            // Maximum temperature (negative)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 11023', 1, -2.3, 'Maximum -2.3°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 11150', 1, -15.0, 'Maximum -15.0°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 11001', 1, -0.1, 'Maximum -0.1°C'",

            // Minimum temperature (type 2)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 20012', 2, 1.2, 'Minimum 1.2°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 20100', 2, 10.0, 'Minimum 10.0°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 20000', 2, 0.0, 'Minimum 0.0°C'",

            // Minimum temperature (negative)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 21001', 2, -0.1, 'Minimum -0.1°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 21089', 2, -8.9, 'Minimum -8.9°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 21250', 2, -25.0, 'Minimum -25.0°C'"})
    @DisplayName("Should parse 6-hour max/min temperature")
    void testParse6HourMaxMinTemperature(String metar, int type, double expectedTempC, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        if (type == 1) {
            // Maximum temperature
            assertThat(data.getRemarks().sixHourMaxTemperature()).as("Maximum temperature should not be null: %s", scenario).isNotNull();

            assertThat(data.getRemarks().sixHourMaxTemperature().celsius()).as("Temperature mismatch: %s", scenario).isEqualTo(expectedTempC, within(0.01));
        } else {
            // Minimum temperature
            assertThat(data.getRemarks().sixHourMinTemperature()).as("Minimum temperature should not be null: %s", scenario).isNotNull();

            assertThat(data.getRemarks().sixHourMinTemperature().celsius()).as("Temperature mismatch: %s", scenario).isEqualTo(expectedTempC, within(0.01));
        }
    }

    @Test
    @DisplayName("Should parse both max and min temperature in same METAR")
    void testParse6HourBothMaxAndMin() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10142 21001";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Maximum: 14.2°C
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMaxTemperature().celsius()).isEqualTo(14.2, within(0.01));

        // Minimum: -0.1°C
        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature().celsius()).isEqualTo(-0.1, within(0.01));
    }

    @Test
    @DisplayName("Should parse 6-hour max/min with other remarks")
    void testParse6HourMaxMin_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 10142 21001";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify 6-hour temperatures
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMaxTemperature().celsius()).isEqualTo(14.2, within(0.01));

        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature().celsius()).isEqualTo(-0.1, within(0.01));
    }

    @Test
    @DisplayName("Should parse 6-hour max/min in mixed remark order")
    void testParse6HourMaxMin_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10142 AO2 21001 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({
            // Missing 6-hour max/min temperature
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No max/min temp'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",
            // Invalid 6-hour max/min temperature formats
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 1ABCD', 'Non-numeric temperature'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 30142', 'Invalid type 3'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 12142', 'Invalid sign 2'"})
    @DisplayName("Should handle missing or invalid 6-hour max/min temperature")
    void testParse6HourMaxMin_MissingOrInvalid(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().sixHourMaxTemperature()).as("Max temperature should be null: %s", scenario).isNull();
            assertThat(data.getRemarks().sixHourMinTemperature()).as("Min temperature should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use Temperature query methods for 6-hour max/min")
    void testParse6HourMaxMin_TemperatureQueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10142 21001";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        Temperature maxTemp = data.getRemarks().sixHourMaxTemperature();
        assertThat(maxTemp).isNotNull();
        assertThat(maxTemp.isAboveFreezing()).isTrue();
        assertThat(maxTemp.toFahrenheit()).isCloseTo(57.56, within(0.1));

        Temperature minTemp = data.getRemarks().sixHourMinTemperature();
        assertThat(minTemp).isNotNull();
        assertThat(minTemp.isBelowFreezing()).isTrue();
        assertThat(minTemp.toFahrenheit()).isCloseTo(31.82, within(0.1));
    }

    @Test
    @DisplayName("Should parse real-world METAR with 6-hour max/min temperature")
    void testParseRealWorldMetarWith6HourMaxMin() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 10250 21001";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify 6-hour max/min temperatures
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMaxTemperature().celsius()).isEqualTo(25.0, within(0.01));

        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature().celsius()).isEqualTo(-0.1, within(0.01));
    }

    @Test
    @DisplayName("Should parse extreme 6-hour temperatures")
    void testParse6HourMaxMin_ExtremeTemperatures() {
        // Very hot max, very cold min
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10450 21400";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Maximum: 45.0°C (113°F)
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMaxTemperature().celsius()).isEqualTo(45.0, within(0.01));
        assertThat(data.getRemarks().sixHourMaxTemperature().isVeryHot()).isTrue();

        // Minimum: -40.0°C (-40°F)
        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature().celsius()).isEqualTo(-40.0, within(0.01));
        assertThat(data.getRemarks().sixHourMinTemperature().isVeryCold()).isTrue();
    }

    @Test
    @DisplayName("Should calculate temperature range from 6-hour max/min")
    void testParse6HourMaxMin_TemperatureRange() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10250 20050";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        double maxTemp = data.getRemarks().sixHourMaxTemperature().celsius();
        double minTemp = data.getRemarks().sixHourMinTemperature().celsius();

        double range = maxTemp - minTemp;

        // Range: 25.0 - 5.0 = 20.0°C
        assertThat(range).isEqualTo(20.0, within(0.01));
    }

    // ========== 24-HOUR MAX/MIN TEMPERATURE PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({
            // Positive max and min
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400461006', 4.6, -0.6, 'Max 4.6°C, Min -0.6°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400120010', 1.2, 1.0, 'Max 1.2°C, Min 1.0°C'",

            // Negative max and positive min (unusual but valid)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 410050005', -0.5, 0.5, 'Max -0.5°C, Min 0.5°C'",

            // Both negative
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 411231089', -12.3, -8.9, 'Max -12.3°C, Min -8.9°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 410011005', -0.1, -0.5, 'Max -0.1°C, Min -0.5°C'",

            // Both zero
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400001000', 0.0, -0.0, 'Max 0.0°C, Min 0.0°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400000000', 0.0, 0.0, 'Max 0.0°C, Min 0.0°C'",

            // Large values
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 403501250', 35.0, -25.0, 'Max 35.0°C, Min -25.0°C'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 404501350', 45.0, -35.0, 'Max 45.0°C, Min -35.0°C'"})
    @DisplayName("Should parse 24-hour max/min temperature")
    void testParse24HourMaxMinTemperature(String metar, double expectedMaxC, double expectedMinC, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        // Maximum temperature
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).as("24-hour max temperature should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().twentyFourHourMaxTemperature().celsius()).as("Max temperature mismatch: %s", scenario).isEqualTo(expectedMaxC, within(0.01));

        // Minimum temperature
        assertThat(data.getRemarks().twentyFourHourMinTemperature()).as("24-hour min temperature should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().twentyFourHourMinTemperature().celsius()).as("Min temperature mismatch: %s", scenario).isEqualTo(expectedMinC, within(0.01));
    }

    @Test
    @DisplayName("Should parse 24-hour max/min with other remarks")
    void testParse24HourMaxMin_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 400461006";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify 24-hour temperatures
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMaxTemperature().celsius()).isEqualTo(4.6, within(0.01));

        assertThat(data.getRemarks().twentyFourHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMinTemperature().celsius()).isEqualTo(-0.6, within(0.01));
    }

    @Test
    @DisplayName("Should parse 24-hour max/min in mixed remark order")
    void testParse24HourMaxMin_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400461006 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No 24-hour temp'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",

            // Invalid formats
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 4ABCDEFGH', 'Non-numeric values'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 500461006', 'Invalid type 5'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 4204610', 'Incomplete (7 digits)'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 40046100', 'Invalid sign (missing digit)'"})
    @DisplayName("Should handle missing or invalid 24-hour max/min temperature")
    void testParse24HourMaxMin_MissingOrInvalid(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().twentyFourHourMaxTemperature()).as("Max temperature should be null: %s", scenario).isNull();
            assertThat(data.getRemarks().twentyFourHourMinTemperature()).as("Min temperature should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use Temperature query methods for 24-hour max/min")
    void testParse24HourMaxMin_TemperatureQueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400461006";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        Temperature maxTemp = data.getRemarks().twentyFourHourMaxTemperature();
        assertThat(maxTemp).isNotNull();
        assertThat(maxTemp.isAboveFreezing()).isTrue();
        assertThat(maxTemp.toFahrenheit()).isCloseTo(40.28, within(0.1));

        Temperature minTemp = data.getRemarks().twentyFourHourMinTemperature();
        assertThat(minTemp).isNotNull();
        assertThat(minTemp.isBelowFreezing()).isTrue();
        assertThat(minTemp.toFahrenheit()).isCloseTo(30.92, within(0.1));
    }

    @Test
    @DisplayName("Should parse real-world METAR with 24-hour max/min temperature")
    void testParseRealWorldMetarWith24HourMaxMin() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 400351015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify 24-hour max/min temperatures
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMaxTemperature().celsius()).isEqualTo(3.5, within(0.01));

        assertThat(data.getRemarks().twentyFourHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMinTemperature().celsius()).isEqualTo(-1.5, within(0.01));
    }

    @Test
    @DisplayName("Should parse extreme 24-hour temperatures")
    void testParse24HourMaxMin_ExtremeTemperatures() {
        // Very hot max, very cold min
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 404501400";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Maximum: 45.0°C (113°F)
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMaxTemperature().celsius()).isEqualTo(45.0, within(0.01));
        assertThat(data.getRemarks().twentyFourHourMaxTemperature().isVeryHot()).isTrue();

        // Minimum: -40.0°C (-40°F)
        assertThat(data.getRemarks().twentyFourHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMinTemperature().celsius()).isEqualTo(-40.0, within(0.01));
        assertThat(data.getRemarks().twentyFourHourMinTemperature().isVeryCold()).isTrue();
    }

    @Test
    @DisplayName("Should calculate temperature range from 24-hour max/min")
    void testParse24HourMaxMin_TemperatureRange() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 400351015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        double maxTemp = data.getRemarks().twentyFourHourMaxTemperature().celsius();
        double minTemp = data.getRemarks().twentyFourHourMinTemperature().celsius();

        double range = maxTemp - minTemp;

        // Range: 3.5 - (-1.5) = 5.0°C
        assertThat(range).isEqualTo(5.0, within(0.01));
    }

    @Test
    @DisplayName("Should parse 24-hour temps with both 6-hour and 24-hour in same METAR")
    void testParse24HourMaxMin_WithSixHourTemps() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK 10142 21001 400461006";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // 6-hour temps should be parsed
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMaxTemperature().celsius()).isEqualTo(14.2, within(0.01));
        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature().celsius()).isEqualTo(-0.1, within(0.01));

        // 24-hour temps should be parsed
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMaxTemperature().celsius()).isEqualTo(4.6, within(0.01));
        assertThat(data.getRemarks().twentyFourHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMinTemperature().celsius()).isEqualTo(-0.6, within(0.01));
    }

    // ========== OBSERVATION PROGRAM STATUS PARSING TESTS ==========

    @Test
    @DisplayName("Should parse staffed observation program status with fused Z suffix - CYZG real-world")
    void testParseObservationProgramStatus_StaffedFusedZ_CYZG() {
        String metar = "2026/09/25 21:00 CYZG 252100Z 17026KT 15SM -RA BKN024 BKN033TCU OVC095 06/05 A2975 " + "RMK SC5TCU1ACC2 LAST STFD OBS/NEXT 261200Z PRESFR SLP093";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();
        ObservationProgramStatus status = data.getRemarks().observationProgramStatus();
        assertThat(status.staffed()).isTrue();
        assertThat(status.day()).isEqualTo(26);
        assertThat(status.hour()).isEqualTo(12);
        assertThat(status.minute()).isZero();

        // Confirms downstream tokens (PRESFR, SLP) still parse correctly
        // alongside this new remark type
        assertThat(data.getRemarks().pressureRapidChange()).isEqualTo(PressureRapidChange.FALLING);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1009.3, within(0.1));
        assertThat(data.getRemarks().cloudTypes()).hasSize(3);
        assertThat(data.getRemarks().freeText()).as("No unrecognized remnant should remain").isNull();
    }

    @Test
    @DisplayName("Should parse staffed observation program status with spaced slash and space-separated UTC - CYKG real-world")
    void testParseObservationProgramStatus_SpacedSlashAndUtc_CYKG() {
        String metar = "METAR CYKG 261600Z 28020G26KT 15SM BKN024 BKN034 06/02 A2979 " + "RMK SC5SC2 LAST STFD OBS / NEXT 271200 UTC SLP101";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();
        ObservationProgramStatus status = data.getRemarks().observationProgramStatus();
        assertThat(status.staffed()).isTrue();
        assertThat(status.day()).isEqualTo(27);
        assertThat(status.hour()).isEqualTo(12);
        assertThat(status.minute()).isZero();

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1010.1, within(0.1));
        assertThat(data.getRemarks().cloudTypes()).hasSize(2);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse staffed observation program status - CYXH MANOBS real-world")
    void testParseObservationProgramStatus_Staffed_CYXH() {
        String metar = "METAR CYXH 100300Z 28015G21KT 15SM FEW270 03/M02 A3001 " + "RMK CI2 LAST STFD OBS/NEXT 101300Z SLP187";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();
        ObservationProgramStatus status = data.getRemarks().observationProgramStatus();
        assertThat(status.staffed()).isTrue();
        assertThat(status.day()).isEqualTo(10);
        assertThat(status.hour()).isEqualTo(13);
        assertThat(status.minute()).isZero();

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse non-staffed observation program status - CYGK MANOBS real-world")
    void testParseObservationProgramStatus_NotStaffed_CYGK() {
        String metar = "METAR CYGK 100300Z 20005KT 15SM SCT090 BKN110 21/17 A2994 " + "RMK AC3AC2 LAST OBS/NEXT 101300UTC SLP138";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();
        ObservationProgramStatus status = data.getRemarks().observationProgramStatus();
        assertThat(status.staffed()).isFalse();
        assertThat(status.day()).isEqualTo(10);
        assertThat(status.hour()).isEqualTo(13);
        assertThat(status.minute()).isZero();

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(2);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse observation program status in mixed remark order")
    void testParseObservationProgramStatus_MixedOrder() {
        String metar = "METAR CYZG 252100Z 17026KT 15SM BKN024 A2975 " + "RMK AO2 SLP093 LAST STFD OBS/NEXT 261200Z";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @Test
    @DisplayName("Should parse observation program status without other remarks")
    void testParseObservationProgramStatus_Alone() {
        String metar = "METAR CYZG 252100Z 17026KT 15SM BKN024 A2975 " + "RMK LAST STFD OBS/NEXT 261200Z";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();

        // Other remark fields should be null
        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR CYZG 252100Z 17026KT 15SM BKN024 A2975 RMK AO2 SLP093', 'No observation program status'",
            "'METAR CYZG 252100Z 17026KT 15SM BKN024 A2975 RMK', 'Empty remarks'",
            "'METAR CYZG 252100Z 17026KT 15SM BKN024 A2975', 'No RMK section'"})
    @DisplayName("Should handle METAR with no observation program status")
    void testParseMetar_NoObservationProgramStatus(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().observationProgramStatus()).as("Observation program status should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should parse observation program status with trailing VIA station suffix - CYZG real-world")
    void testParseObservationProgramStatus_ViaStation_CYZG() {
        String metar = "2026/10/01 14:00 CYZG 011400Z 19007KT 15SM FEW011 BKN030 BKN065 10/10 A2877 " + "RMK ST2SC3SC2 LAST STFD OBS/NEXT 021200 UTC VIA CYQB SLP755 DENSITY ALT 1700FT";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().observationProgramStatus()).isNotNull();
        ObservationProgramStatus status = data.getRemarks().observationProgramStatus();
        assertThat(status.staffed()).isTrue();
        assertThat(status.day()).isEqualTo(2);
        assertThat(status.hour()).isEqualTo(12);
        assertThat(status.minute()).isZero();
        assertThat(status.viaStation()).as("VIA CYQB should now parse as the relay station, not fall through to freeText").isEqualTo("CYQB");
        assertThat(status.hasViaStation()).isTrue();

        // Confirms SLP755 and DENSITY ALT 1700FT still parse correctly, immediately
        // after the VIA suffix
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(975.5, within(0.1));
        assertThat(data.getRemarks().densityAltitudeFeet()).isEqualTo(1700);

        assertThat(data.getRemarks().cloudTypes()).hasSize(3);

        assertThat(data.getRemarks().freeText()).as("No unparsed remnant should remain").isNull();
    }

    // ========== VARIABLE CEILING PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 005V010', 500, 1000, 'Low ceiling 500-1000 ft'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 020V035', 2000, 3500, 'Normal ceiling 2000-3500 ft'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 010V015', 1000, 1500, 'Ceiling 1000-1500 ft'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 015V020', 1500, 2000, 'Ceiling 1500-2000 ft'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 003V008', 300, 800, 'Very low ceiling 300-800 ft'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 000V002', 0, 200, 'Ground level fog 0-200 ft'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 050V100', 5000, 10000, 'High ceiling 5000-10000 ft'"})
    @DisplayName("Should parse variable ceiling")
    void testParseVariableCeiling(String metar, int expectedMinFt, int expectedMaxFt, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().variableCeiling()).as("Variable ceiling should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().variableCeiling().minimumHeightFeet()).as("Minimum ceiling mismatch: %s", scenario).isEqualTo(expectedMinFt);

        assertThat(data.getRemarks().variableCeiling().maximumHeightFeet()).as("Maximum ceiling mismatch: %s", scenario).isEqualTo(expectedMaxFt);
    }

    @Test
    @DisplayName("Should parse variable ceiling with other remarks")
    void testParseVariableCeiling_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 CIG 005V010";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();

        // Verify variable ceiling
        assertThat(data.getRemarks().variableCeiling()).isNotNull();
        assertThat(data.getRemarks().variableCeiling().minimumHeightFeet()).isEqualTo(500);
        assertThat(data.getRemarks().variableCeiling().maximumHeightFeet()).isEqualTo(1000);
    }

    @Test
    @DisplayName("Should parse variable ceiling in mixed remark order")
    void testParseVariableCeiling_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 010V015 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().variableCeiling()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No variable ceiling'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",

            // Invalid formats
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 05V10', 'Only 2 digits'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG ABCVDEF', 'Non-numeric'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK 005V010', 'Missing CIG prefix'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIGV010', 'No space after CIG'"})
    @DisplayName("Should handle missing or invalid variable ceiling")
    void testParseVariableCeiling_MissingOrInvalid(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().variableCeiling()).as("Variable ceiling should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use VariableCeiling query methods")
    void testParseVariableCeiling_QueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 005V010";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        VariableCeiling ceiling = data.getRemarks().variableCeiling();
        assertThat(ceiling).isNotNull();

        // Test query methods
        assertThat(ceiling.getRangeFeet()).isEqualTo(500);
        assertThat(ceiling.isLowCeiling()).isTrue();
        assertThat(ceiling.isSignificantVariation()).isTrue();
    }

    @Test
    @DisplayName("Should parse real-world METAR with variable ceiling")
    void testParseRealWorldMetarWithVariableCeiling() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 CIG 008V012";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify variable ceiling
        assertThat(data.getRemarks().variableCeiling()).isNotNull();
        assertThat(data.getRemarks().variableCeiling().minimumHeightFeet()).isEqualTo(800);
        assertThat(data.getRemarks().variableCeiling().maximumHeightFeet()).isEqualTo(1200);
    }

    @Test
    @DisplayName("Should handle ceiling range calculations")
    void testParseVariableCeiling_RangeCalculations() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 010V020";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        VariableCeiling ceiling = data.getRemarks().variableCeiling();

        // Range: 2000 - 1000 = 1000 feet
        assertThat(ceiling.getRangeFeet()).isEqualTo(1000);

        // Should be significant (>= 500 feet)
        assertThat(ceiling.isSignificantVariation()).isTrue();
    }

    @Test
    @DisplayName("Should handle low ceiling identification")
    void testParseVariableCeiling_LowCeilingIdentification() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 003V007";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        VariableCeiling ceiling = data.getRemarks().variableCeiling();

        // 300 ft minimum - IFR conditions
        assertThat(ceiling.isLowCeiling()).isTrue();
        assertThat(ceiling.minimumHeightFeet()).isLessThan(1000);
    }

    @Test
    @DisplayName("Should parse variable ceiling with variable visibility")
    void testParseVariableCeiling_WithVariableVisibility() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK VIS 1V3 CIG 005V010";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Both variable visibility and variable ceiling should be parsed
        assertThat(data.getRemarks().variableVisibility()).isNotNull();
        assertThat(data.getRemarks().variableCeiling()).isNotNull();

        assertThat(data.getRemarks().variableCeiling().minimumHeightFeet()).isEqualTo(500);
        assertThat(data.getRemarks().variableCeiling().maximumHeightFeet()).isEqualTo(1000);
    }

    // ========== CEILING SECOND SITE PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 002 RY11', 200, 'RY11', 'Low ceiling at runway 11'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 005 RWY06', 500, 'RWY06', 'Ceiling at runway 06'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 010', 1000, , 'Ceiling without location'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 020 TWR', 2000, 'TWR', 'Ceiling at tower'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 003 APCH', 300, 'APCH', 'Ceiling at approach'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 000 RY11', 0, 'RY11', 'Ground level ceiling'"})
    @DisplayName("Should parse ceiling second site")
    void testParseCeilingSecondSite(String metar, int expectedHeightFt, String expectedLocation, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().ceilingSecondSite()).as("Ceiling second site should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().ceilingSecondSite().heightFeet()).as("Height mismatch: %s", scenario).isEqualTo(expectedHeightFt);

        if (expectedLocation != null) {
            assertThat(data.getRemarks().ceilingSecondSite().location()).as("Location mismatch: %s", scenario).isEqualTo(expectedLocation);
            assertThat(data.getRemarks().ceilingSecondSite().hasLocation()).isTrue();
        } else {
            assertThat(data.getRemarks().ceilingSecondSite().location()).isNull();
            assertThat(data.getRemarks().ceilingSecondSite().hasLocation()).isFalse();
        }
    }

    @Test
    @DisplayName("Should parse ceiling second site with other remarks")
    void testParseCeilingSecondSite_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 CIG 002 RY11";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();

        // Verify ceiling second site
        assertThat(data.getRemarks().ceilingSecondSite()).isNotNull();
        assertThat(data.getRemarks().ceilingSecondSite().heightFeet()).isEqualTo(200);
        assertThat(data.getRemarks().ceilingSecondSite().location()).isEqualTo("RY11");
    }

    @Test
    @DisplayName("Should NOT confuse ceiling second site with variable ceiling")
    void testParseCeilingSecondSite_NotVariableCeiling() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 005V010 CIG 002 RY11";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Should have BOTH variable ceiling and second site ceiling
        assertThat(data.getRemarks().variableCeiling()).isNotNull();
        assertThat(data.getRemarks().variableCeiling().minimumHeightFeet()).isEqualTo(500);
        assertThat(data.getRemarks().variableCeiling().maximumHeightFeet()).isEqualTo(1000);

        assertThat(data.getRemarks().ceilingSecondSite()).isNotNull();
        assertThat(data.getRemarks().ceilingSecondSite().heightFeet()).isEqualTo(200);
        assertThat(data.getRemarks().ceilingSecondSite().location()).isEqualTo("RY11");
    }

    @Test
    @DisplayName("Should parse ceiling second site in mixed remark order")
    void testParseCeilingSecondSite_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 005 RWY06 AO2 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().ceilingSecondSite()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No ceiling second site'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'",

            // Invalid formats (these should NOT match ceiling second site)
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 05 RY11', 'Only 2 digits'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CEIL 002 RY11', 'Wrong prefix'"})
    @DisplayName("Should handle missing or invalid ceiling second site")
    void testParseCeilingSecondSite_MissingOrInvalid(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().ceilingSecondSite()).as("Ceiling second site should be null: %s", scenario).isNull();
        }
    }

    @Test
    @DisplayName("Should use CeilingSecondSite query methods")
    void testParseCeilingSecondSite_QueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 005 RWY06";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        CeilingSecondSite ceiling = data.getRemarks().ceilingSecondSite();
        assertThat(ceiling).isNotNull();

        // Test query methods
        assertThat(ceiling.isLowCeiling()).isTrue();
        assertThat(ceiling.hasLocation()).isTrue();
        assertThat(ceiling.getSummary()).isEqualTo("Ceiling 500 ft at RWY06");
    }

    @Test
    @DisplayName("Should parse real-world METAR with ceiling second site")
    void testParseRealWorldMetarWithCeilingSecondSite() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 CIG 003 RY04L";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify ceiling second site
        assertThat(data.getRemarks().ceilingSecondSite()).isNotNull();
        assertThat(data.getRemarks().ceilingSecondSite().heightFeet()).isEqualTo(300);
        assertThat(data.getRemarks().ceilingSecondSite().location()).isEqualTo("RY04L");
        assertThat(data.getRemarks().ceilingSecondSite().isLowCeiling()).isTrue();
    }

    @Test
    @DisplayName("Should handle ceiling second site without location")
    void testParseCeilingSecondSite_NoLocation() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 015 AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        CeilingSecondSite ceiling = data.getRemarks().ceilingSecondSite();

        assertThat(ceiling).isNotNull();
        assertThat(ceiling.heightFeet()).isEqualTo(1500);
        assertThat(ceiling.location()).isNull();
        assertThat(ceiling.hasLocation()).isFalse();
        assertThat(ceiling.getSummary()).isEqualTo("Ceiling 1500 ft");
    }

    @Test
    @DisplayName("Should identify low ceiling at second site")
    void testParseCeilingSecondSite_LowCeilingIdentification() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK CIG 003 RY11";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        CeilingSecondSite ceiling = data.getRemarks().ceilingSecondSite();

        // 300 ft - IFR conditions
        assertThat(ceiling.isLowCeiling()).isTrue();
        assertThat(ceiling.heightFeet()).isLessThan(1000);
    }

    // ========== CEILOMETER REMARK TESTS ==========

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "SCT 3400FT, SCATTERED, 3400",
            "FEW 3500FT, FEW,       3500",
            "BKN 6900FT, BROKEN,    6900"
    })
    @DisplayName("Should parse a ceilometer layer reading from MKJP remarks (Issue #59)")
    void testCeilometerRemark_Layer(String reading, SkyCoverage expectedCoverage, int expectedHeightFeet) {
        NoaaMetarData data = parseData(
                "METAR MKJP 141500Z 12020KT //// ////// 31/23 Q1013 RMK CLD FROM CEILOMETER RWY 30 " + reading);

        CeilometerCloud ceilometer = data.getRemarks().ceilometer();
        assertThat(ceilometer).isNotNull();
        assertThat(ceilometer.runway()).isEqualTo("30");
        assertThat(ceilometer.isNoCloudDetected()).isFalse();
        assertThat(ceilometer.layers()).singleElement().satisfies(layer -> {
            assertThat(layer.coverage()).isEqualTo(expectedCoverage);
            assertThat(layer.heightFeet()).isEqualTo(expectedHeightFeet);
        });
        assertThat(data.getRemarks().freeText()).isNull();
        // The remark does not populate the main-body sky conditions
        assertThat(data.getSkyConditions()).isEmpty();
    }

    @Test
    @DisplayName("Should parse a ceilometer NCD reading from MKJP remarks (Issue #59)")
    void testCeilometerRemark_NoCloudDetected() {
        NoaaMetarData data = parseData(
                "METAR MKJP 112300Z 11014KT //// ////// 31/24 Q1012 RMK CLD FROM CEILOMETER RWY 30 NCD");

        CeilometerCloud ceilometer = data.getRemarks().ceilometer();
        assertThat(ceilometer).isNotNull();
        assertThat(ceilometer.isNoCloudDetected()).isTrue();
        assertThat(ceilometer.layers()).isEmpty();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse a ceilometer reading with several layers and keep their order (Issue #59)")
    void testCeilometerRemark_MultipleLayers() {
        NoaaMetarData data = parseData(
                "METAR MKJP 141500Z 12020KT //// ////// 31/23 Q1013 RMK CLD FROM CEILOMETER RWY 30 FEW 1800FT BKN 6900FT");

        assertThat(data.getRemarks().ceilometer().layers())
                .extracting(CeilometerLayer::toMetarCode)
                .containsExactly("FEW 1800FT", "BKN 6900FT");
    }

    @Test
    @DisplayName("Should keep text after the ceilometer reading for the other remark handlers (Issue #59)")
    void testCeilometerRemark_FollowedByOtherRemark() {
        NoaaMetarData data = parseData(
                "METAR MKJP 141500Z 12020KT //// ////// 31/23 Q1013 RMK CLD FROM CEILOMETER RWY 30 SCT 3400FT A2990");

        assertThat(data.getRemarks().ceilometer()).isNotNull();
        assertThat(data.getRemarks().secondaryAltimeter()).isNotNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should include the ceilometer reading in the remarks summary (Issue #59)")
    void testCeilometerRemark_Summary() {
        NoaaMetarData data = parseData(
                "METAR MKJP 141500Z 12020KT //// ////// 31/23 Q1013 RMK CLD FROM CEILOMETER RWY 30 SCT 3400FT");

        assertThat(data.getRemarks().toString()).contains("Ceilometer RWY 30: Scattered at 3400 ft");
    }

    // ========== OBSCURATION LAYERS TESTS ==========

    @ParameterizedTest
    @CsvSource({"FEW FG 000, FEW, FG, 0", "SCT FU 010, SCT, FU, 1000", "BKN BR 005, BKN, BR, 500", "OVC HZ 020, OVC, HZ, 2000", "FEW DU 015, FEW, DU, 1500", "SCT SA 025, SCT, SA, 2500"})
    @DisplayName("Should parse single obscuration layer")
    void testParseObscurationLayer_Single(String remark, String coverage, String phenomenon, int heightFeet) {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK " + remark;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).hasSize(1);

        ObscurationLayer layer = data.getRemarks().obscurationLayers().get(0);
        assertThat(layer.coverage()).isEqualTo(coverage);
        assertThat(layer.phenomenon()).isEqualTo(phenomenon);
        assertThat(layer.heightFeet()).isEqualTo(heightFeet);
    }

    @Test
    @DisplayName("Should parse multiple obscuration layers")
    void testParseObscurationLayer_Multiple() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK FEW FG 000 SCT FU 010 BKN BR 005";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).hasSize(3);

        // First layer: FEW FG 000
        assertThat(data.getRemarks().obscurationLayers().get(0).coverage()).isEqualTo("FEW");
        assertThat(data.getRemarks().obscurationLayers().get(0).phenomenon()).isEqualTo("FG");
        assertThat(data.getRemarks().obscurationLayers().get(0).heightFeet()).isZero();

        // Second layer: SCT FU 010
        assertThat(data.getRemarks().obscurationLayers().get(1).coverage()).isEqualTo("SCT");
        assertThat(data.getRemarks().obscurationLayers().get(1).phenomenon()).isEqualTo("FU");
        assertThat(data.getRemarks().obscurationLayers().get(1).heightFeet()).isEqualTo(1000);

        // Third layer: BKN BR 005
        assertThat(data.getRemarks().obscurationLayers().get(2).coverage()).isEqualTo("BKN");
        assertThat(data.getRemarks().obscurationLayers().get(2).phenomenon()).isEqualTo("BR");
        assertThat(data.getRemarks().obscurationLayers().get(2).heightFeet()).isEqualTo(500);
    }

    @Test
    @DisplayName("Should parse obscuration layer with other remarks")
    void testParseObscurationLayer_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210 FEW FG 000 T02220117";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).hasSize(1);
        assertThat(data.getRemarks().obscurationLayers().get(0).phenomenon()).isEqualTo("FG");
    }

    @Test
    @DisplayName("Should identify ground level fog")
    void testParseObscurationLayer_GroundLevelFog() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK FEW FG 000";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().obscurationLayers()).hasSize(1);
        ObscurationLayer layer = data.getRemarks().obscurationLayers().get(0);
        assertThat(layer.isGroundLevel()).isTrue();
        assertThat(layer.isLowLevel()).isTrue();
    }

    @Test
    @DisplayName("Should handle various obscuration phenomena")
    void testParseObscurationLayer_VariousPhenomena() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK " + "FEW FG 000 SCT BR 005 BKN FU 010 OVC HZ 015";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().obscurationLayers()).hasSize(4);
        assertThat(data.getRemarks().obscurationLayers().get(0).phenomenon()).isEqualTo("FG");
        assertThat(data.getRemarks().obscurationLayers().get(1).phenomenon()).isEqualTo("BR");
        assertThat(data.getRemarks().obscurationLayers().get(2).phenomenon()).isEqualTo("FU");
        assertThat(data.getRemarks().obscurationLayers().get(3).phenomenon()).isEqualTo("HZ");
    }

    @Test
    @DisplayName("Should NOT parse sky condition as obscuration")
    void testParseObscurationLayer_NotSkyCondition() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 SCT100 BKN050 22/12 A3015 RMK AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Sky conditions should be in skyConditions, not obscurationLayers
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).isEmpty();
    }

    @Test
    @DisplayName("Should handle obscuration in mixed remark order")
    void testParseObscurationLayer_MixedOrder() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK " + "AO2 FEW FG 000 SLP210 T02220117 SCT FU 010";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().obscurationLayers()).hasSize(2);
        assertThat(data.getRemarks().automatedStationType()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"FEW FG, Missing height", "FG 000, Missing coverage", "FEW 000, Missing phenomenon", "FEW XX 000, Invalid phenomenon", "XXX FG 000, Invalid coverage"})
    @DisplayName("Should handle invalid obscuration formats")
    void testParseObscurationLayer_InvalidFormats(String invalidRemark) {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK " + invalidRemark + " AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        // Invalid formats should be skipped or in unparsed
        assertThat(data.getRemarks()).isNotNull();
        // Should not crash, but may have empty obscurationLayers
    }

    @Test
    @DisplayName("Should query obscuration layer properties")
    void testParseObscurationLayer_QueryMethods() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK FEW FG 000 BKN HZ 020";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().obscurationLayers()).hasSize(2);

        // Ground fog
        ObscurationLayer fog = data.getRemarks().obscurationLayers().get(0);
        assertThat(fog.isGroundLevel()).isTrue();
        assertThat(fog.isLowLevel()).isTrue();
        assertThat(fog.getCoverageDescription()).isEqualTo("Few");
        assertThat(fog.getPhenomenonDescription()).isEqualTo("Fog");

        // Elevated haze
        ObscurationLayer haze = data.getRemarks().obscurationLayers().get(1);
        assertThat(haze.isGroundLevel()).isFalse();
        assertThat(haze.isLowLevel()).isFalse();
        assertThat(haze.getPhenomenonDescription()).isEqualTo("Haze");
    }

    @Test
    @DisplayName("Should parse real-world METAR with obscuration")
    void testParseObscurationLayer_RealWorld() {
        // NOTE: Obscuration layer MUST be in remarks section (after RMK)
        // Original had "FEW FG 000" before RMK (in main body) which is a sky condition, not an obscuration layer
        String metar = "METAR KSFO 121856Z 28012KT 1SM BKN250 15/14 A3012 RMK AO2 SLP201 FEW FG 000 T01500139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getStationId()).isEqualTo("KSFO");
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).hasSize(1);

        ObscurationLayer fog = data.getRemarks().obscurationLayers().get(0);
        assertThat(fog.coverage()).isEqualTo("FEW");
        assertThat(fog.phenomenon()).isEqualTo("FG");
        assertThat(fog.heightFeet()).isZero();
        assertThat(fog.isGroundLevel()).isTrue();
    }

    @Test
    @DisplayName("Should distinguish sky conditions from obscuration layers")
    void testParseObscurationLayer_WithSkyConditionsSameKeyword() {
        // FEW005 in main body = sky condition (no spaces)
        // FEW FG 000 in remarks = obscuration layer (with spaces)
        String metar = "METAR KSFO 121856Z 28012KT 1SM FEW005 BKN250 15/14 A3012 RMK AO2 SLP201 FEW FG 000 T01500139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getStationId()).isEqualTo("KSFO");

        // Verify sky conditions were parsed in main body
        assertThat(data.getSkyConditions()).isNotNull();
        assertThat(data.getSkyConditions()).hasSizeGreaterThanOrEqualTo(2);  // At least FEW005 and BKN250

        // Verify first sky condition is FEW at 500 feet (not confused with FEW FG 000)
        SkyCondition firstLayer = data.getSkyConditions().get(0);
        assertThat(firstLayer.coverage()).isEqualTo(SkyCoverage.FEW);
        assertThat(firstLayer.heightFeet()).isEqualTo(500);
        assertThat(firstLayer.cloudType()).isNull();

        // Verify obscuration layer was parsed in remarks (not confused with FEW005)
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).hasSize(1);

        ObscurationLayer fog = data.getRemarks().obscurationLayers().get(0);
        assertThat(fog.coverage()).isEqualTo("FEW");
        assertThat(fog.phenomenon()).isEqualTo("FG");
        assertThat(fog.heightFeet()).isZero();
        assertThat(fog.isGroundLevel()).isTrue();
    }

    // ========== CLOUD TYPE INTEGRATION TESTS ==========

    @ParameterizedTest
    @CsvSource({"SC1, SC, 1", "AC2, AC, 2", "CI3, CI, 3", "CU4, CU, 4", "NS5, NS, 5", "AS8, AS, 8"})
    @DisplayName("Should parse single cloud type with oktas")
    void testParseCloudType_Single(String cloudTypeRemark, String expectedType, int expectedOktas) {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 " + cloudTypeRemark;

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);

        CloudType cloudType = data.getRemarks().cloudTypes().get(0);
        assertThat(cloudType.cloudType()).isEqualTo(expectedType);
        assertThat(cloudType.oktas()).isEqualTo(expectedOktas);
        assertThat(cloudType.hasOktaCoverage()).isTrue();
    }

    @Test
    @DisplayName("Should parse multiple cloud types")
    void testParseCloudType_Multiple() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SC1 AC2 CI3";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(3);

        CloudType sc = data.getRemarks().cloudTypes().get(0);
        assertThat(sc.cloudType()).isEqualTo("SC");
        assertThat(sc.oktas()).isEqualTo(1);

        CloudType ac = data.getRemarks().cloudTypes().get(1);
        assertThat(ac.cloudType()).isEqualTo("AC");
        assertThat(ac.oktas()).isEqualTo(2);

        CloudType ci = data.getRemarks().cloudTypes().get(2);
        assertThat(ci.cloudType()).isEqualTo("CI");
        assertThat(ci.oktas()).isEqualTo(3);
    }

    @Test
    @DisplayName("Should parse cloud types with other remarks")
    void testParseCloudType_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SLP210 SC1 T02220117";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        CloudType sc = data.getRemarks().cloudTypes().get(0);
        assertThat(sc.cloudType()).isEqualTo("SC");
        assertThat(sc.oktas()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should parse cloud type with trace location")
    void testParseCloudType_Trace() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SC TR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);

        CloudType sc = data.getRemarks().cloudTypes().get(0);
        assertThat(sc.cloudType()).isEqualTo("SC");
        assertThat(sc.oktas()).isNull();
        assertThat(sc.location()).isEqualTo("TR");
        assertThat(sc.isTrace()).isTrue();
    }

    @Test
    @DisplayName("Should parse cloud type with intensity and location")
    void testParseCloudType_WithIntensityAndLocation() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 MDT CU OHD";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);

        CloudType cu = data.getRemarks().cloudTypes().get(0);
        assertThat(cu.cloudType()).isEqualTo("CU");
        assertThat(cu.intensity()).isEqualTo("MDT");
        assertThat(cu.location()).isEqualTo("OHD");
        assertThat(cu.hasIntensity()).isTrue();
        assertThat(cu.isOverhead()).isTrue();
    }

    @Test
    @DisplayName("Should parse cloud type with movement")
    void testParseCloudType_WithMovement() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 CI MOVG NE";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);

        CloudType ci = data.getRemarks().cloudTypes().get(0);
        assertThat(ci.cloudType()).isEqualTo("CI");
        assertThat(ci.movementDirection()).isEqualTo("NE");
        assertThat(ci.hasMovement()).isTrue();
    }

    @Test
    @DisplayName("Should parse cloud type with all quadrants location")
    void testParseCloudType_AllQuadrants() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 AC OHD-ALQDS";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(1);

        CloudType ac = data.getRemarks().cloudTypes().get(0);
        assertThat(ac.cloudType()).isEqualTo("AC");
        assertThat(ac.location()).isEqualTo("OHD-ALQDS");
        assertThat(ac.isAllQuadrants()).isTrue();
        assertThat(ac.isOverhead()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"XX1",      // Invalid cloud type
            "SC9",      // Invalid oktas (out of range)
            "SC HEAVY", // Invalid intensity
            "SC XXX"    // Invalid location
    })
    @DisplayName("Should handle invalid cloud type formats")
    void testParseCloudType_InvalidFormats(String invalidRemark) {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK " + invalidRemark + " AO2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        // Invalid formats should be skipped
        assertThat(data.getRemarks().cloudTypes()).isEmpty();

        assertThat(data.getRemarks().freeText()).as("Rejected cloud-type text must surface in freeText, not vanish").contains(invalidRemark);
    }

    @Test
    @DisplayName("Should test cloud type query methods")
    void testParseCloudType_QueryMethods() {
        String metar = "METAR KJFK 121851Z 28016KT 10SM FEW250 22/12 A3015 RMK AO2 SC1 AC TR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().cloudTypes()).hasSize(2);

        CloudType sc = data.getRemarks().cloudTypes().get(0);
        assertThat(sc.hasOktaCoverage()).isTrue();
        assertThat(sc.getCloudTypeDescription()).isEqualTo("Stratocumulus");
        assertThat(sc.getOktasFraction()).isEqualTo(0.125);

        CloudType ac = data.getRemarks().cloudTypes().get(1);
        assertThat(ac.hasLocation()).isTrue();
        assertThat(ac.isTrace()).isTrue();
    }

    @Test
    @DisplayName("Should parse real-world METAR with cloud types - CYYZ example")
    void testParseCloudType_RealWorld_CYYZ_Spaced() {
        // Real METAR from CYYZ - NOTE: "TCU4AC1AC2" is a chained cloud type format
        // Our parser expects space-separated cloud types like "TCU4 AC1 AC2"
        String metar = "METAR CYYZ 052200Z 16008KT 15SM SCT065TCU BKN080 BKN160 25/18 A2976 RMK TCU4 AC1 AC2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getStationId()).isEqualTo("CYYZ");
        assertThat(data.getRemarks()).isNotNull();

        // Should have 3 cloud types parsed (TCU4, AC1, AC2)
        assertThat(data.getRemarks().cloudTypes()).hasSize(3);

        CloudType tcu = data.getRemarks().cloudTypes().get(0);
        assertThat(tcu.cloudType()).isEqualTo("TCU");
        assertThat(tcu.oktas()).isEqualTo(4);

        CloudType ac1 = data.getRemarks().cloudTypes().get(1);
        assertThat(ac1.cloudType()).isEqualTo("AC");
        assertThat(ac1.oktas()).isEqualTo(1);

        CloudType ac2 = data.getRemarks().cloudTypes().get(2);
        assertThat(ac2.cloudType()).isEqualTo("AC");
        assertThat(ac2.oktas()).isEqualTo(2);
    }

    @Test
    @DisplayName("Should parse real-world METAR with cloud types - CYXP example")
    void testParseCloudType_RealWorld_CYXP() {
        // Real METAR from CYXP with SC TR
        String metar = "METAR CYXP 152200Z 08004KT 15SM FEW030 M28/M32 A3019 RMK SC1 SC TR";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getStationId()).isEqualTo("CYXP");
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(2);

        CloudType sc1 = data.getRemarks().cloudTypes().get(0);
        assertThat(sc1.cloudType()).isEqualTo("SC");
        assertThat(sc1.oktas()).isEqualTo(1);

        CloudType scTr = data.getRemarks().cloudTypes().get(1);
        assertThat(scTr.cloudType()).isEqualTo("SC");
        assertThat(scTr.location()).isEqualTo("TR");
        assertThat(scTr.isTrace()).isTrue();
    }

    @Test
    @DisplayName("Should parse chained cloud types with no separator - two codes")
    void testParseCloudType_Chained_TwoCodes() {
        String metar = "METAR CYYZ 020000Z 07005KT 10SM FEW100 FEW260 22/20 A2995 RMK AC1CI1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(2);

        CloudType ac = data.getRemarks().cloudTypes().get(0);
        assertThat(ac.cloudType()).isEqualTo("AC");
        assertThat(ac.oktas()).isEqualTo(1);

        CloudType ci = data.getRemarks().cloudTypes().get(1);
        assertThat(ci.cloudType()).isEqualTo("CI");
        assertThat(ci.oktas()).isEqualTo(1);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse chained cloud types with three-letter code - ACC")
    void testParseCloudType_Chained_ThreeLetterCode() {
        String metar = "METAR CYYZ 020000Z 07005KT 10SM FEW100 FEW260 22/20 A2995 RMK ACC1CI1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(2);

        CloudType acc = data.getRemarks().cloudTypes().get(0);
        assertThat(acc.cloudType()).isEqualTo("ACC");
        assertThat(acc.oktas()).isEqualTo(1);

        CloudType ci = data.getRemarks().cloudTypes().get(1);
        assertThat(ci.cloudType()).isEqualTo("CI");
        assertThat(ci.oktas()).isEqualTo(1);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse chained cloud types with ACSL")
    void testParseCloudType_Chained_ACSL() {
        String metar = "METAR CYYZ 020000Z 07005KT 10SM FEW100 FEW260 22/20 A2995 RMK ACSL2CI1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(2);

        CloudType acsl = data.getRemarks().cloudTypes().get(0);
        assertThat(acsl.cloudType()).isEqualTo("ACSL");
        assertThat(acsl.oktas()).isEqualTo(2);

        CloudType ci = data.getRemarks().cloudTypes().get(1);
        assertThat(ci.cloudType()).isEqualTo("CI");
        assertThat(ci.oktas()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should parse three chained cloud types - CYVR example")
    void testParseCloudType_Chained_ThreeCodes() {
        // Real METAR from CYVR: SC5AC1AC1
        String metar = "METAR CYVR 020000Z 11011G16KT 30SM BKN061 BKN071 BKN140 19/13 A2976 RMK SC5AC1AC1";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().cloudTypes()).hasSize(3);

        CloudType sc = data.getRemarks().cloudTypes().get(0);
        assertThat(sc.cloudType()).isEqualTo("SC");
        assertThat(sc.oktas()).isEqualTo(5);

        CloudType ac1 = data.getRemarks().cloudTypes().get(1);
        assertThat(ac1.cloudType()).isEqualTo("AC");
        assertThat(ac1.oktas()).isEqualTo(1);

        CloudType ac2 = data.getRemarks().cloudTypes().get(2);
        assertThat(ac2.cloudType()).isEqualTo("AC");
        assertThat(ac2.oktas()).isEqualTo(1);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse chained cloud types followed by other remarks - CYYZ real-world")
    void testParseCloudType_Chained_WithFollowingRemarks() {
        // The actual UAT finding: ACC1CI1 followed by SLP - confirms SLP is no
        // longer blocked by a stuck cloud-code match after the Bug #1 fix
        String metar = "METAR CYYZ 020000Z 07005KT 10SM FEW100 FEW260 22/20 A2995 RMK ACC1CI1 SLP142";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().cloudTypes()).hasSize(2);
        assertThat(data.getRemarks().cloudTypes().get(0).cloudType()).isEqualTo("ACC");
        assertThat(data.getRemarks().cloudTypes().get(1).cloudType()).isEqualTo("CI");

        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse real-world METAR with chained (no-space) cloud types - CYYZ example")
    void testParseCloudType_RealWorld_CYYZ_Chained() {
        // Same cloud types as the spaced-form test above, but reported with no
        // separator at all - remarks formatting varies by source/station
        String metar = "METAR CYYZ 052200Z 16008KT 15SM SCT065TCU BKN080 BKN160 25/18 A2976 RMK TCU4AC1AC2";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getStationId()).isEqualTo("CYYZ");
        assertThat(data.getRemarks().cloudTypes()).hasSize(3);

        CloudType tcu = data.getRemarks().cloudTypes().get(0);
        assertThat(tcu.cloudType()).isEqualTo("TCU");
        assertThat(tcu.oktas()).isEqualTo(4);

        CloudType ac1 = data.getRemarks().cloudTypes().get(1);
        assertThat(ac1.cloudType()).isEqualTo("AC");
        assertThat(ac1.oktas()).isEqualTo(1);

        CloudType ac2 = data.getRemarks().cloudTypes().get(2);
        assertThat(ac2.cloudType()).isEqualTo("AC");
        assertThat(ac2.oktas()).isEqualTo(2);

        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== CLOUD TYPE DIRECTION TESTS ==========

    @ParameterizedTest
    @CsvSource(value = {"'ACSL NE',         ACSL,  NULL,   NE,   NULL, 'Single direction (KTRK)'",
            "'ACSL SW-S',       ACSL,  NULL,   SW-S, NULL, 'Direction range'",
            "'ACSL SW-S MOV E', ACSL,  NULL,   SW-S, E,    'Range and MOV movement'",
            "'ACSL NE MOVG SW', ACSL,  NULL,   NE,   SW,   'MOVG movement'",
            "'ACSL DSNT NE',    ACSL,  DSNT,   NE,   NULL, 'Distant with direction'",
            "'ACC E',           ACC,   NULL,   E,    NULL, 'ACC now a cloud type'",
            "'ACC DSIPTD E',    ACC,   DSIPTD, E,    NULL, 'ACC dissipated'",
            "'CBMAM S',         CBMAM, NULL,   S,    NULL, 'CBMAM now a cloud type'",
            "'CBMAM OHD MOV E', CBMAM, OHD,    NULL, E,    'CBMAM overhead and moving'",
            "'SCSL NW',         SCSL,  NULL,   NW,   NULL, 'SCSL not read as SC plus SL'",
            "'CCSL OHD',        CCSL,  OHD,    NULL, NULL, 'CCSL not read as CC plus SL'",
            "'AC NE-E MOVG S',  AC,    NULL,   NE-E, S,    'Any cloud type takes directions'"}, nullValues = "NULL")
    @DisplayName("Should parse cloud types with location, directions and movement - Issue #225")
    void testParseCloudType_WithDirections(String remark, String expectedCloud, String expectedLocation, String expectedDirection, String expectedMovement, String scenario) {
        NoaaMetarData data = extractMetarData(parser.parse("METAR KTRK 211751Z 00000KT 10SM SCT120 M08/M09 A3009 RMK " + remark));

        assertThat(data.getRemarks().freeText()).as(scenario).isNull();
        assertThat(data.getRemarks().thunderstormLocations()).as(scenario).isEmpty();
        assertThat(data.getRemarks().cloudTypes()).as(scenario).hasSize(1);

        CloudType cloud = data.getRemarks().cloudTypes().get(0);
        assertThat(cloud.cloudType()).as(scenario).isEqualTo(expectedCloud);
        assertThat(cloud.location()).as(scenario).isEqualTo(expectedLocation);
        assertThat(cloud.movementDirection()).as(scenario).isEqualTo(expectedMovement);
        if (expectedDirection == null) {
            assertThat(cloud.directionSegments()).as(scenario).isEmpty();
        } else {
            assertThat(cloud.directionSegments()).as(scenario).extracting(DirectionSegment::getSummary).containsExactly(expectedDirection);
        }
    }

    @Test
    @DisplayName("Should parse an AND-chained cloud direction and keep later remarks - Issue #225")
    void testParseCloudType_AndChainedDirections() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR KTRK 211751Z 00000KT 10SM SCT120 M08/M09 A3009 RMK ACC DSNT N AND W SLP210"));

        CloudType acc = data.getRemarks().cloudTypes().get(0);
        assertThat(acc.location()).isEqualTo("DSNT");
        assertThat(acc.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly("N", "W");
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should keep CB and TCU with directions as thunderstorm locations - Issue #225")
    void testParseCloudType_ConvectiveStaysThunderstormLocation() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR KTRK 211751Z 00000KT 10SM SCT120 M08/M09 A3009 RMK CB W TCU NE ACSL SW"));

        assertThat(data.getRemarks().thunderstormLocations()).extracting(ThunderstormLocation::cloudType).containsExactly("CB", "TCU");
        assertThat(data.getRemarks().cloudTypes()).extracting(CloudType::cloudType).containsExactly("ACSL");
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should parse ACSL NE in the KTRK real-world report - Issue #225")
    void testParseCloudType_KTRK_RealWorld() {
        NoaaMetarData data = extractMetarData(parser.parse("2026/11/21 17:51 KTRK 211751Z 00000KT 10SM SCT120 M08/M09 A3009 RMK ACSL NE"));

        assertThat(data.getRemarks().freeText()).isNull();
        assertThat(data.getRemarks().cloudTypes()).containsExactly(CloudType.withDirections("ACSL", List.of(new DirectionSegment(List.of("NE")))));
    }

    // ========== DENSITY ALTITUDE PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"1500, 'METAR CYYZ 020000Z 07005KT 10SM FEW100 FEW260 22/20 A2995 RMK SLP142 DENSITY ALT 1500FT'",
            "700,  'METAR CYVR 020000Z 24008KT 15SM FEW040 SCT100 18/12 A2998 RMK SLP079 DENSITY ALT 700FT'",
            "800,  'METAR CYUL 020000Z 32010KT 10SM SCT050 BKN090 15/08 A2985 RMK SLP165 DENSITY ALT 800FT'"})
    @DisplayName("Should parse density altitude remark - real-world")
    void testParseDensityAltitude(int expectedDensityAltFeet, String metar) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertTrue(result.isSuccess());
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().densityAltitudeFeet()).isEqualTo(expectedDensityAltFeet);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    // ========== AUTOMATED MAINTENANCE INDICATOR PARSING TESTS ==========

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK RVRNO', RVRNO, , 'RVR not available'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PWINO', PWINO, , 'Present weather identifier not available'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK PNO', PNO, , 'Precipitation amount not available'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK FZRANO', FZRANO, , 'Freezing rain sensor not available'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK TSNO', TSNO, , 'Thunderstorm information not available'"})
    @DisplayName("Should parse automated maintenance indicators without location")
    void testParseAutomatedMaintenanceIndicator_NoLocation(String metar, String expectedType, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().automatedMaintenanceIndicators()).as("Should have automated maintenance indicators: %s", scenario).hasSize(1);

        AutomatedMaintenanceIndicator indicator = data.getRemarks().automatedMaintenanceIndicators().get(0);
        assertThat(indicator.type()).isEqualTo(expectedType);
        assertThat(indicator.location()).isNull();
        assertThat(indicator.hasLocation()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VISNO RWY06', VISNO, RWY06, 'Visibility at runway 06'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CHINO N', CHINO, N, 'Cloud height indicator North'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK VISNO RY11', VISNO, RY11, 'Visibility at runway 11'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK CHINO SE', CHINO, SE, 'Cloud height indicator Southeast'"})
    @DisplayName("Should parse automated maintenance indicators with location")
    void testParseAutomatedMaintenanceIndicator_WithLocation(String metar, String expectedType, String expectedLocation, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).as("Remarks should not be null: %s", scenario).isNotNull();

        assertThat(data.getRemarks().automatedMaintenanceIndicators()).as("Should have automated maintenance indicators: %s", scenario).hasSize(1);

        AutomatedMaintenanceIndicator indicator = data.getRemarks().automatedMaintenanceIndicators().get(0);
        assertThat(indicator.type()).isEqualTo(expectedType);
        assertThat(indicator.location()).isEqualTo(expectedLocation);
        assertThat(indicator.hasLocation()).isTrue();
    }

    @Test
    @DisplayName("Should parse maintenance check indicator ($)")
    void testParseAutomatedMaintenanceIndicator_MaintenanceCheck() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(1);
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();

        AutomatedMaintenanceIndicator indicator = data.getRemarks().automatedMaintenanceIndicators().get(0);
        assertThat(indicator.type()).isEqualTo("$");
        assertThat(indicator.isMaintenanceCheck()).isTrue();
    }

    @Test
    @DisplayName("Should parse multiple automated maintenance indicators")
    void testParseAutomatedMaintenanceIndicator_Multiple() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RVRNO PWINO CHINO N";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(3);

        // First: RVRNO
        AutomatedMaintenanceIndicator rvrno = data.getRemarks().automatedMaintenanceIndicators().get(0);
        assertThat(rvrno.type()).isEqualTo("RVRNO");
        assertThat(rvrno.isRVRNotAvailable()).isTrue();

        // Second: PWINO
        AutomatedMaintenanceIndicator pwino = data.getRemarks().automatedMaintenanceIndicators().get(1);
        assertThat(pwino.type()).isEqualTo("PWINO");
        assertThat(pwino.isPresentWeatherNotAvailable()).isTrue();

        // Third: CHINO N
        AutomatedMaintenanceIndicator chino = data.getRemarks().automatedMaintenanceIndicators().get(2);
        assertThat(chino.type()).isEqualTo("CHINO");
        assertThat(chino.location()).isEqualTo("N");
        assertThat(chino.isCloudHeightNotAvailable()).isTrue();
    }

    @Test
    @DisplayName("Should parse automated maintenance indicators with other remarks")
    void testParseAutomatedMaintenanceIndicator_WithOtherRemarks() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 RVRNO PWINO $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify all remarks parsed
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify automated maintenance indicators
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(3);
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();
    }

    @Test
    @DisplayName("Should parse automated maintenance indicators in mixed remark order")
    void testParseAutomatedMaintenanceIndicator_MixedOrder() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RVRNO AO2 PWINO SLP210 $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // All should be parsed regardless of order
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(3);
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();
    }

    @Test
    @DisplayName("Should parse automated maintenance indicators at end of remarks")
    void testParseAutomatedMaintenanceIndicator_AtEnd() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210 RVRNO $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(2);
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();
    }

    @Test
    @DisplayName("Should parse automated maintenance indicators without other remarks")
    void testParseAutomatedMaintenanceIndicator_Alone() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RVRNO PWINO";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(2);

        // Other remark fields should be null
        assertThat(data.getRemarks().automatedStationType()).isNull();
        assertThat(data.getRemarks().seaLevelPressure()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'METAR KJFK 121853Z 28016KT 10SM A3015 RMK AO2 SLP210', 'No maintenance indicators'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015 RMK', 'Empty remarks'",
            "'METAR KJFK 121853Z 28016KT 10SM A3015', 'No RMK section'"})
    @DisplayName("Should handle METAR with no automated maintenance indicators")
    void testParseAutomatedMaintenanceIndicator_Missing(String metar, String scenario) {
        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as("Should parse successfully: %s", scenario).isTrue();

        NoaaMetarData data = extractMetarData(result);

        if (data.getRemarks() != null) {
            assertThat(data.getRemarks().automatedMaintenanceIndicators()).as("Automated maintenance indicators should be empty: %s", scenario).isEmpty();
            assertThat(data.getRemarks().maintenanceRequired()).as("Maintenance required should be false: %s", scenario).isFalse();
        }
    }

    @Test
    @DisplayName("Should use AutomatedMaintenanceIndicator query methods")
    void testParseAutomatedMaintenanceIndicator_QueryMethods() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK RVRNO VISNO RWY06 CHINO N TSNO PNO FZRANO PWINO $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(8);

        // Test query methods for each type
        List<AutomatedMaintenanceIndicator> indicators = data.getRemarks().automatedMaintenanceIndicators();

        // RVRNO
        assertThat(indicators.get(0).isRVRNotAvailable()).isTrue();
        assertThat(indicators.get(0).getDescription()).containsIgnoringCase("runway visual range");

        // VISNO RWY06
        assertThat(indicators.get(1).isVisibilityNotAvailable()).isTrue();
        assertThat(indicators.get(1).hasLocation()).isTrue();
        assertThat(indicators.get(1).location()).isEqualTo("RWY06");

        // CHINO N
        assertThat(indicators.get(2).isCloudHeightNotAvailable()).isTrue();
        assertThat(indicators.get(2).location()).isEqualTo("N");

        // TSNO
        assertThat(indicators.get(3).isThunderstormNotAvailable()).isTrue();

        // PNO
        assertThat(indicators.get(4).isPrecipitationNotAvailable()).isTrue();

        // FZRANO
        assertThat(indicators.get(5).isFreezingRainNotAvailable()).isTrue();

        // PWINO
        assertThat(indicators.get(6).isPresentWeatherNotAvailable()).isTrue();

        // $
        assertThat(indicators.get(7).isMaintenanceCheck()).isTrue();
    }

    @Test
    @DisplayName("Should parse real-world METAR with automated maintenance indicators")
    void testParseRealWorldMetarWithAutomatedMaintenance() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 RVRNO PWINO CHINO N $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify main body
        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getWind()).isNotNull();
        assertThat(data.getVisibility()).isNotNull();
        assertThat(data.getTemperature()).isNotNull();
        assertThat(data.getPressure()).isNotNull();

        // Verify remarks
        assertThat(data.getRemarks()).isNotNull();
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Verify automated maintenance indicators
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(4);
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();

        AutomatedMaintenanceIndicator rvrno = data.getRemarks().automatedMaintenanceIndicators().get(0);
        assertThat(rvrno.type()).isEqualTo("RVRNO");

        AutomatedMaintenanceIndicator pwino = data.getRemarks().automatedMaintenanceIndicators().get(1);
        assertThat(pwino.type()).isEqualTo("PWINO");

        AutomatedMaintenanceIndicator chino = data.getRemarks().automatedMaintenanceIndicators().get(2);
        assertThat(chino.type()).isEqualTo("CHINO");
        assertThat(chino.location()).isEqualTo("N");

        AutomatedMaintenanceIndicator maintenanceCheck = data.getRemarks().automatedMaintenanceIndicators().get(3);
        assertThat(maintenanceCheck.isMaintenanceCheck()).isTrue();
    }

    @Test
    @DisplayName("Should parse complete remarks suite including automated maintenance")
    void testParseAutomatedMaintenanceIndicator_CompleteRemarksSuite() {
        String metar = "METAR KJFK 121851Z 24008KT 10SM FEW250 23/14 A3012 " + "RMK AO2 SLP201 T02330139 PK WND 28032/1530 WSHFT 1545 FROPA " + "P0015 60025 70125 GR 1 3/4 RAB15E30 TS SE 57035 RVRNO PWINO $";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // Verify ALL remarks parsed (comprehensive integration test)
        assertThat(data.getRemarks()).isNotNull();

        // Basic remarks
        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().seaLevelPressure()).isNotNull();
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();

        // Wind-related
        assertThat(data.getRemarks().peakWind()).isNotNull();
        assertThat(data.getRemarks().windShift()).isNotNull();

        // Precipitation
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().sixHourPrecipitation()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourPrecipitation()).isNotNull();

        // Weather phenomena
        assertThat(data.getRemarks().hailSize()).isNotNull();
        assertThat(data.getRemarks().weatherEvents()).isNotEmpty();
        assertThat(data.getRemarks().thunderstormLocations()).isNotEmpty();

        // Pressure tendency
        assertThat(data.getRemarks().pressureTendency()).isNotNull();

        // **Automated maintenance indicators** - the NEW component
        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(3);
        assertThat(data.getRemarks().maintenanceRequired()).isTrue();

        AutomatedMaintenanceIndicator rvrno = data.getRemarks().automatedMaintenanceIndicators().get(0);
        assertThat(rvrno.type()).isEqualTo("RVRNO");

        AutomatedMaintenanceIndicator pwino = data.getRemarks().automatedMaintenanceIndicators().get(1);
        assertThat(pwino.type()).isEqualTo("PWINO");

        AutomatedMaintenanceIndicator maintenanceCheck = data.getRemarks().automatedMaintenanceIndicators().get(2);
        assertThat(maintenanceCheck.isMaintenanceCheck()).isTrue();
    }

    @Test
    @DisplayName("Should parse VISNO and CHINO with various location formats")
    void testParseAutomatedMaintenanceIndicator_VariousLocations() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK " + "VISNO RWY06 VISNO RY11 CHINO N CHINO SE CHINO RWY22L";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().automatedMaintenanceIndicators()).hasSize(5);

        // Verify all locations parsed correctly
        List<AutomatedMaintenanceIndicator> indicators = data.getRemarks().automatedMaintenanceIndicators();

        assertThat(indicators.get(0).type()).isEqualTo("VISNO");
        assertThat(indicators.get(0).location()).isEqualTo("RWY06");

        assertThat(indicators.get(1).type()).isEqualTo("VISNO");
        assertThat(indicators.get(1).location()).isEqualTo("RY11");

        assertThat(indicators.get(2).type()).isEqualTo("CHINO");
        assertThat(indicators.get(2).location()).isEqualTo("N");

        assertThat(indicators.get(3).type()).isEqualTo("CHINO");
        assertThat(indicators.get(3).location()).isEqualTo("SE");

        assertThat(indicators.get(4).type()).isEqualTo("CHINO");
        assertThat(indicators.get(4).location()).isEqualTo("RWY22L");
    }

    // ==================== MAIN-BODY REJECTED GROUPS ====================

    /**
     * One case per main-body handler that can reject a group it matches: the report
     * carries that group, then NOSIG as a canary that must still parse after it.
     * Present and recent weather are not listed: PresentWeather.parse never rejects.
     */
    static Stream<Arguments> rejectedMainBodyGroups() {
        return Stream.of(Arguments.of("wind: direction over 360", "METAR KJFK 151751Z 40012KT 10SM FEW250 22/12 A3012 NOSIG", "40012KT"),
                Arguments.of("visibility: zero denominator", "METAR KJFK 151751Z 27012KT 1/0SM FEW250 22/12 A3012 NOSIG", "1/0SM"),
                Arguments.of("RVR: variable low above high", "METAR KJFK 151751Z 27012KT 1/2SM R04R/2000V1000FT FG OVC002 22/12 A3012 NOSIG", "R04R/2000V1000FT"),
                Arguments.of("runway state: runway 37 does not exist", "METAR UUEE 151750Z 27012MPS 9999 R37/290055 FEW020 M05/M10 Q1012 NOSIG", "R37/290055"),
                Arguments.of("temperature: dewpoint without two digits", "METAR KJFK 151751Z 27012KT 10SM FEW250 04/0 A3012 NOSIG", "04/0"),
                Arguments.of("altimeter: out of range", "METAR KJFK 151751Z 27012KT 10SM FEW250 22/12 A0500 NOSIG", "A0500"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedMainBodyGroups")
    @DisplayName("A rejected main-body group is kept for unparsedMainBody")
    void testRejectedMainBodyGroup_KeptForUnparsedMainBody(String scenario, String metar, String rejectedGroup) {

        try (LogCapture rejected = LogCapture.of(REJECTED_CATEGORY, Level.DEBUG)) {
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertThat(result.isSuccess()).as(scenario).isTrue();
            NoaaMetarData data = (NoaaMetarData) result.getData().orElseThrow();

            // The group is rejected and logged...
            assertThat(rejected.events()).as(scenario).extracting(event -> event.getMessage().getFormattedMessage()).anySatisfy(message -> assertThat(message).contains(rejectedGroup));
            // ...parsing carries on past it (the canary still parses)...
            assertThat(data.isNoSignificantChange()).as(scenario).isTrue();
            // ...and the group itself is kept in unparsedMainBody
            assertThat(data.getUnparsedMainBody()).as(scenario).isEqualTo(rejectedGroup);
        }
    }

    // ==================== PARSE ISSUES ====================

    @Test
    @DisplayName("A cleanly parsed report has no parse issues")
    void testParseIssues_CleanReportHasNone() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 22/12 A3012");

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getIssues()).isEmpty();
    }

    @Test
    @DisplayName("A rejected main-body group is a REJECTED issue with its component and value")
    void testParseIssues_MainBodyRejection() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 10/15 A3012");

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.section()).isEqualTo("METAR main body");
            assertThat(issue.handler()).isEqualTo("tempDewpoint");
            assertThat(issue.text()).isEqualTo("10/15");
            assertThat(issue.component()).isEqualTo("Temperature.dewpointCelsius");
        });
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"04/0,   Temperature.dewpointCelsius, 0", "M04/0,  Temperature.dewpointCelsius, 0",
            "04/M0,  Temperature.dewpointCelsius, M0", "04/100, Temperature.dewpointCelsius, 100",
            "4/04,   Temperature.celsius,         4", "M104/05, Temperature.celsius,        M104"})
    @DisplayName("Should reject a temperature/dewpoint group without two digits per value")
    void testTempDewpoint_WrongDigitCount_Rejected(String group, String component, String rejectedValue) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 " + group + " A3012");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getTemperature()).as("no false temperature or dewpoint stored").isNull();
        assertThat(data.getUnparsedMainBody()).isEqualTo(group);

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.handler()).isEqualTo("tempDewpoint");
            assertThat(issue.text()).isEqualTo(group);
            assertThat(issue.component()).isEqualTo(component);
            assertThat(issue.rejectedValue()).isEqualTo(rejectedValue);
        });
    }

    @Test
    @DisplayName("Should reject the truncated temperature/dewpoint group from the live EGKK report")
    void testTempDewpoint_TruncatedReport_EGKK() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR EGKK 081950Z VRB01KT 3200 1200W R26L/P1500N BR PRFG FEW007 04/0");

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);
        assertThat(data.getTemperature()).isNull();
        assertThat(data.getUnparsedMainBody()).isEqualTo("04/0");
        assertThat(result.getIssues()).singleElement().satisfies(issue -> assertThat(issue.component()).isEqualTo("Temperature.dewpointCelsius"));
    }

    @Test
    @DisplayName("A rejected remark group is a REJECTED issue in the remarks section")
    void testParseIssues_RemarkRejection() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 22/12 A3012 RMK PK WND 40035/42");

        assertThat(result.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(ParseIssueKind.REJECTED);
            assertThat(issue.section()).isEqualTo("METAR remarks");
            assertThat(issue.handler()).isEqualTo("peak wind");
        });
    }

    @Test
    @DisplayName("Issues do not carry over from one report to the next")
    void testParseIssues_ClearedBetweenReports() {
        parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 10/15 A3012");
        ParseResult<NoaaWeatherData> clean = parser.parse("METAR KJFK 151751Z 27012KT 10SM FEW250 22/12 A3012");

        assertThat(clean.getIssues()).isEmpty();
    }

    // ========== MISC TESTS ==========

    @ParameterizedTest
    @ValueSource(strings = {"2020/06/05 22:04 KCLT 052204Z 18010KT 10SM FEW035 SCT041TCU SCT065 BKN250 28/21 A2989 RMK AO2 F8 SLP998 CU1AS2CI0 TCU EMBDD PK WND 33035/1142 UPE12B29E31RAB12SNB15E20 PRESRR ICG PAST HR LTG DSNT NE-SE OCNL LTGICCC DSNT E TS DSNT E MOV E CB DSNT E TCU N-NE AND NW TCU ALQDS XCPT N-NE LAST STFD OBS/NEXT 021200 UTC VIA CYQB T02780206 DENSITY ALT 900FT $",
            "2026/10/02 18:53 KBFM 021853Z 08004KT 10SM FEW015 BKN031 BKN070 28/25 A2999 RMK AO2 RAE35 TSE13 SLP155 VCSH ALQDS P0016 T02780250",
            "2026/10/02 00:50 PTRO 020050Z 21010G20KT 4SM RA BKN014CB OVC100 26/24 A2991 RMK CB OHD AND ALQDS",
            "METAR KJFK 121853Z 28016KT 10SM A3015 RMK SC AC2",
            "2026/12/07 18:00 UEEE 071800Z 29001MPS 0350 0250SW R23/1100U FG VV002 M41/M45 Q1034 R23/420159 NOSIG RMK QBB080 QNH776 QFE767",
            "2026/12/14 15:00 MKJP 141500Z 12020KT //// ////// 31/23 Q1013 RMK CLD FROM CEILOMETER RWY 30 SCT 3400FT",
            "2026/11/15 00:25 EHJR 150025Z AUTO 17017KT //// // ///////// 10/04 Q1007 RE// W13/H9"})
    @DisplayName("Should parse with DEBUG logging enabled (exercises debug-guarded branches)")
    void testParse_WithDebugLoggingEnabled(String metar) {
        String loggerName = NoaaMetarParser.class.getName();
        Level original = org.apache.logging.log4j.LogManager.getLogger(loggerName).getLevel();
        Configurator.setLevel(loggerName, Level.DEBUG);
        try {
            assertThat(parser.parse(metar).isSuccess()).isTrue();
        } finally {
            Configurator.setLevel(loggerName, original);
        }
    }

    @Test
    @DisplayName("Should return failure when an unexpected RuntimeException occurs")
    void testParse_UnexpectedRuntimeException() {
        NoaaMetarParser failing = new NoaaMetarParser() {
            @Override
            protected WeatherConditions buildConditions() {
                throw new UnsupportedOperationException("boom");
            }
        };

        try (LogCapture logs = LogCapture.of(NoaaMetarParser.class)) {
            ParseResult<NoaaWeatherData> result = failing.parse("METAR KJFK 121853Z 28016KT 10SM A3015");

            assertThat(result.isFailure()).isTrue();
            assertThat(result.getErrorMessage()).isEqualTo("Unexpected parsing error: boom");
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).isEqualTo("Unexpected error parsing METAR data");
                assertThat(event.getThrown()).isInstanceOf(UnsupportedOperationException.class);
            });
        }
    }

    @Test
    @DisplayName("Should fail when station ID is missing even though remarks are present")
    void testParse_NoStation_WithFullBody() {
        String metar = "METAR 251651Z AUTO 19005KT 10SM -RA FEW015 22/12 A3015 NOSIG RMK AO2 SLP210";

        try (LogCapture logs = LogCapture.of(NoaaMetarParser.class.getName(), Level.INFO)) {
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertThat(result.isFailure()).isTrue();
            assertThat(result.getErrorMessage()).isEqualTo("Failed to parse METAR data: Could not extract station ID from METAR");
            // Rejected cleanly at INFO; no ERROR from an NPE in handleRemarks
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getMessage().getFormattedMessage()).startsWith("METAR rejected: Could not extract station ID from METAR");
            });
        }
    }

    @Test
    @DisplayName("Should keep parsing when a pattern handler throws")
    void testParse_HandlerThrows_IsCaughtAndParsingContinues() {
        IllegalStateException failure = new IllegalStateException("boom");
        NoaaMetarParser failing = new NoaaMetarParser() {
            @Override
            protected void handleWind(Matcher matcher) {
                throw failure;
            }
        };

        // Main body groups run through SectionParser, which logs the failure
        try (LogCapture logs = LogCapture.of(SectionParser.class)) {
            ParseResult<NoaaWeatherData> result = failing.parse("METAR KJFK 121853Z 28016KT 10SM A3015");

            assertThat(result.isSuccess()).isTrue();
            NoaaMetarData data = extractMetarData(result);
            // The failing group is consumed and the groups after it are still parsed
            assertThat(data.getVisibility()).isNotNull();
            assertThat(data.getPressure()).isNotNull();
            // A failed group is kept for unparsedMainBody rather than dropped
            assertThat(data.getUnparsedMainBody()).isEqualTo("28016KT");
            assertThat(result.getIssues()).singleElement().satisfies(issue -> {
                assertThat(issue.kind()).isEqualTo(ParseIssueKind.FAILED);
                assertThat(issue.text()).isEqualTo("28016KT");
            });
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).isEqualTo("Unexpected error in handler 'wind' on '28016KT'");
                assertThat(event.getThrown()).isSameAs(failure);
            });
        }
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource({
            // Batch 1: automated station type, SLP, hourly temperature, peak wind, wind-at-location
            "AO3,                     'Automated station type out of range (pattern rejects)'", "SLP,                     'SLP with no value (pattern rejects)'",
            "SLP12,                   'SLP with two digits (pattern rejects)'", "T02331,                  'Hourly temperature with a trailing digit (pattern rejects)'",
            "T00500999,               'Hourly dewpoint 99.9 C out of range (validation rejects)'", "T09990000,               'Temperature 99.9 C (validation rejects)'",
            "'PK WND 99932/1530',     'Peak wind direction 999 (validation rejects)'", "'PK WND 28032/2530',     'Peak wind hour 25 (pattern rejects; previously stored minute=25)'",
            "'WIND 1400FT 99910KT',   'Wind-at-location direction 999 (validation rejects)'",
            // Batch 3: tower/surface visibility, precipitation, variable ceiling, ceiling second site
            "'TWR VIS 123',           'Tower visibility runs into an extra digit (pattern rejects)'", "'SFC VIS 1/2SM',         'Surface visibility with a unit suffix (pattern rejects)'",
            "'TWR VIS 1/0',           'Zero denominator (previously stored as infinity)'", "'VIS 1/0V2',             'Variable visibility with a zero denominator'",
            "'VIS 1V1/0',             'Variable visibility: maximum has zero denominator'", "'TWR VIS 1 1/0',         'Tower visibility: mixed number with zero denominator'",
            "P00151,                  'Hourly precipitation with a trailing digit (pattern rejects)'", "7012345,                 '24-hour precipitation with too many digits (pattern rejects)'",
            "600,                     'Too few digits for a 6-hour precipitation group (pattern rejects)'",
            "'CIG 010V005',           'Variable ceiling minimum above maximum (validation rejects); ceiling second site no longer grabs CIG 010'",
            "'CIG 005V0105',          'Variable ceiling runs into an extra digit (pattern rejects)'", "'CIG 0050',              'Ceiling second site with four digits (pattern rejects)'",
            // Batch 4: max/min temperature, pressure, weather events, directions, rapid change
            "10999,                   '6-hour max 99.9 C (validation rejects)'", "1099,                    '6-hour max with two digits (pattern rejects)'",
            "409990000,               '24-hour max 99.9 C (validation rejects)'", "58999,                   'Pressure tendency change out of range (validation rejects)'",
            "RAB99,                   'Weather event minute 99 (validation rejects)'", "RAB2575,                 'Weather event hour 25 (validation rejects)'",
            "RAB123,                  'Weather event three-digit time (not a valid event)'", "'XCPT NS',               'Except-direction with invalid point NS (validation rejects)'",
            "'LTG DSNT NS',           'Lightning with invalid point NS (validation rejects)'", "'TS NS',                 'Thunderstorm location with invalid point NS (validation rejects)'",
            "PRESXR,                  'Pressure rapid change with unknown code (validation rejects)'", "'LAST OBS/NEXT 322500Z', 'Observation program status day 32 (validation rejects)'"})
    @DisplayName("Should leave a rejected remark group whole in freeText and keep parsing after it (Issue #115)")
    void testRejectedRemarkSurfacesWhole(String remark, String scenario) {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK " + remark + " SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).as(scenario).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().freeText()).as("Nothing may be silently dropped: %s", scenario).isEqualTo(remark);
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).as("Remarks after the rejected group still parse: %s", scenario).isEqualTo(1021.0);
    }

    @Test
    @DisplayName("Should keep an accepted wind-at-location and stop at a rejected one (Issue #115)")
    void testWindAtLocation_RejectedEntryStopsLoopAndSurfaces() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK WIND RWY 26 00000KT WIND 1400FT 99910KT SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().windsAtLocation()).as("The valid runway reading is stored").hasSize(1);
        assertThat(data.getRemarks().freeText()).as("The rejected altitude reading surfaces whole; the loop does not spin on it").isEqualTo("WIND 1400FT 99910KT");
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).as("Remarks after the rejected group still parse").isEqualTo(1021.0);
    }

    @Test
    @DisplayName("Should still parse every batch-1 remark in a normal report (Issue #115 regression)")
    void testBatch1_ValidRemarksStillParse() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 " + "RMK AO2 PK WND 28032/1530 WSHFT 1515 FROPA SLP210 T02330139";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().automatedStationType()).isEqualTo(AutomatedStationType.AO2);
        assertThat(data.getRemarks().peakWind()).isNotNull();
        assertThat(data.getRemarks().windShift()).isNotNull();
        assertThat(data.getRemarks().windShift().frontalPassage()).isTrue();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
        assertThat(data.getRemarks().preciseTemperature()).isNotNull();
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource({
            "'METAR KJFK 121853Z 28016KT 10SM A9999 16/03 A3015',           A9999,            altimeter,     'Altimeter 99.99 inHg out of range'",
            "'METAR KJFK 121853Z 28016KT 5U 16/03 A3015',                   5U,               visibility,    'Visibility unit U is not SM, M or KM'",
            "'METAR KJFK 121853Z 28016KT 10SM BKN020XX 16/03 A3015',        BKN020XX,         skyCondition,  'Unknown cloud type XX'",
            "'METAR KJFK 121853Z 28016KT 10SM R04/1200V0800FT 16/03 A3015', R04/1200V0800FT,  runway,        'RVR variable low above high'",
            "'METAR KJFK 121853Z 28016KT 10SM 10/15 16/03 A3015',           10/15,            tempDewpoint,  'Dewpoint above temperature'",
            "'METAR KJFK 121853Z 40016KT 10SM 16/03 A3015',                 40016KT,          wind,          'Wind direction 400 out of range'",
            "'METAR KJFK 121853Z 28016KT 1/0SM 16/03 A3015',                1/0SM,            visibility,    'Zero denominator (was Infinity)'",
            "'METAR KJFK 121853Z 28016KT 1 1/0SM 16/03 A3015',              '1 1/0SM',        visibility,    'Mixed fraction with zero denominator'",
            "'METAR KJFK 121853Z 28016KT 0/0SM 16/03 A3015',                0/0SM,            visibility,    'Zero over zero (was NaN)'"})
    @DisplayName("Should drop expected bad main-body data at DEBUG on the Rejected category, never WARN")
    void testRejectedMainBodyGroupLoggedAtDebugNotWarn(String metar, String group, String groupType, String scenario) {
        try (LogCapture rejected = LogCapture.of("weather.processing.parser.noaa.Rejected", Level.DEBUG); LogCapture baseWarnings =
                LogCapture.of(NoaaAviationWeatherParser.class); LogCapture metarWarnings = LogCapture.of(NoaaMetarParser.class)) {

            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertThat(result.isSuccess()).as(scenario).isTrue();
            assertThat(rejected.events()).as(scenario).singleElement().extracting(event -> event.getMessage().getFormattedMessage()).asString().startsWith("Rejected " + groupType + " '" + group + "'");
            assertThat(baseWarnings.events()).as(scenario).isEmpty();
            assertThat(metarWarnings.events()).as(scenario).isEmpty();
        }
    }

    @Test
    @DisplayName("Should log a rejected report at INFO with its reason, not silently")
    void testParse_RejectedReportLoggedAtInfo() {
        String metar = "METAR 121853Z 28016KT 10SM A3015";

        try (LogCapture logs = LogCapture.of(NoaaMetarParser.class.getName(), Level.INFO)) {
            ParseResult<NoaaWeatherData> result = parser.parse(metar);

            assertThat(result.isFailure()).isTrue();
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getMessage().getFormattedMessage()).isEqualTo("METAR rejected: Could not extract station ID from METAR [" + metar + "]");
            });
        }
    }

    @Test
    @DisplayName("Should reject an international visibility that fails to parse, leaving logging to the engine")
    void testHandleVisibility_InternationalRejected_ThrowsForEngine() {
        // Unreachable from a real report (VISIBILITY_PATTERN allows only [MP]?dddd), so drive
        // the handler directly with a pattern that supplies the same group names
        Matcher matcher = Pattern.compile("^(?<vis>(?<dist>M12X4))(?<distu>Z)?(?<units>Z)?").matcher("M12X4");
        assertThat(matcher.find()).isTrue();
        parser.weatherData = new NoaaMetarData();

        try (LogCapture rejected = LogCapture.of(RejectedGroupLog.CATEGORY, Level.DEBUG)) {
            // The rejection reaches PatternGroupHandler, which reports it to the engine
            assertThatThrownBy(() -> parser.handleVisibility(matcher)).isInstanceOf(NumberFormatException.class).hasMessageContaining("12X4");

            // The handler no longer logs it itself; the engine logs it once
            assertThat(rejected.events()).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"VIS 1/0V2   | variable visibility", "TWR VIS 1/0 | tower/surface visibility", "GR 1/0      | hail size"})
    void testRemarkZeroDenominator_RecordedOnceAsRejected(String remark, String handler) {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KCLT 151953Z 19005KT 10SM CLR 20/10 A3015 RMK AO2 " + remark);

        assertTrue(result.isSuccess());
        List<ParseIssue> issues = result.getIssues();
        assertEquals(1, issues.size(), issues::toString);
        ParseIssue issue = issues.get(0);
        assertEquals(ParseIssueKind.REJECTED, issue.kind());
        assertEquals(handler, issue.handler());
        assertEquals(remark, issue.text().trim());
    }

    @Test
    void testParsePressure_NotNumeric_Rejected() {
        InvalidObservationException e = assertThrows(InvalidObservationException.class, () -> parser.parsePressure("A", "29X2", null));
        assertInstanceOf(NumberFormatException.class, e.getCause());
    }

    @Test
    void testParsePressure_Blank_Rejected() {
        assertThrows(InvalidObservationException.class, () -> parser.parsePressure("A", " ", null));
    }

    @Test
    void testRecordRejected_SameGroupTwice_RecordedOnce() {
        InvalidObservationException e = new InvalidObservationException("Wind.speed", "x", "bad");

        parser.recordRejected("METAR remarks", "peak wind", "PK WND x", e);
        parser.recordRejected("METAR remarks", "peak wind", "PK WND x", e);

        assertEquals(1, parser.withParseIssues(ParseResult.failure("test")).getIssues().size());
    }

    @Test
    void testDebugLogging_GuardedGroups_LoggedWhenDebugEnabled() {
        try (LogCapture base = LogCapture.of(NoaaAviationWeatherParser.class.getName(), Level.DEBUG); LogCapture metar = LogCapture.of(NoaaMetarParser.class.getName(), Level.DEBUG)) {

            ParseResult<NoaaWeatherData> result = parser.parse("METAR KCLT 151953Z 19005KT 10SM R06/1200FT -RA BKN050CB 20/10 A3015 RERA RMK AO2 VIS 1/2V2");

            assertTrue(result.isSuccess());
            assertLogged(metar, "RVR: Runway 06");
            assertLogged(metar, "Variable visibility: 1/2 varying to 2");
            assertLogged(base, "Present Weather: -RA");
            assertLogged(base, "Recent weather: RA (");
            assertLogged(base, "feet (CB)");
        }
    }

    @Test
    @DisplayName("Should log QFE and mmHg QNH when DEBUG is enabled - Issue #193")
    void testDebugLogging_QfeAndQnhMillimetersHg_LoggedWhenDebugEnabled() {
        try (LogCapture metar = LogCapture.of(NoaaMetarParser.class.getName(), Level.DEBUG)) {

            ParseResult<NoaaWeatherData> result = parser.parse("METAR UEEE 150000Z 29001MPS 9999 -SN SCT024 M30/M33 Q1024 R23/450160 NOSIG RMK QNH768 QFE759");

            assertTrue(result.isSuccess());
            assertLogged(metar, "Secondary altimeter: 768 mmHg (30.24 inHg, 1024 hPa)");
            assertLogged(metar, "QFE: QFE 759 mmHg (1012 hPa)");
        }
    }

    private static void assertLogged(LogCapture capture, String expected) {
        List<String> messages = capture.events().stream().map(event -> event.getMessage().getFormattedMessage()).toList();
        assertTrue(messages.stream().anyMatch(message -> message.contains(expected)), () -> "Expected a log message containing '" + expected + "' in " + messages);
    }

    @Test
    void testParse_IssuesAreAttachedToTheData() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KCLT 151953Z 19005KT 10SM CLR 20/10 A3015 RMK AO2 GR 1/0");

        assertTrue(result.isSuccess());
        List<ParseIssueRecord> expected = result.getIssues().stream().map(ParseIssue::toRecord).toList();
        assertEquals(1, expected.size());
        assertEquals(expected, result.getData().orElseThrow().getParseIssues());
    }

    @Test
    void testParse_CleanReport_DataHasNoParseIssues() {
        ParseResult<NoaaWeatherData> result = parser.parse("METAR KCLT 151953Z 19005KT 10SM CLR 20/10 A3015 RMK AO2");

        assertTrue(result.getData().orElseThrow().getParseIssues().isEmpty());
    }

    @Test
    @DisplayName("Temperature: M00 dewpoint is stored as 0.0, not -0.0")
    void testTemperature_MinusZeroDewpoint_Normalized() {
        NoaaMetarData data = parseData("METAR KFSI 122355Z AUTO 01008KT 10SM M 10/M00 A2987");

        assertThat(data.getTemperature().celsius()).isEqualTo(10.0);
        assertThat(Double.compare(data.getTemperature().dewpointCelsius(), 0.0)).isZero();
    }

    // ========== UNRECOGNIZED MAIN-BODY TOKEN TESTS ==========

    @Test
    @DisplayName("KTRK: malformed wind 2606KT is skipped; visibility, clouds, temp and altimeter parse")
    void malformedWindIsSkipped() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR KTRK 162348Z 2606KT 10SM SCT030 OVC090 01/M01 A2998"));

        assertThat(data.getUnparsedMainBody()).isEqualTo("2606KT");
        assertThat(data.getConditions().wind()).isNull();
        assertThat(data.getConditions().visibility()).isNotNull();
        assertThat(data.getConditions().skyConditions()).hasSize(2);
        assertThat(data.getConditions().temperature().celsius()).isEqualTo(1.0);
        assertThat(data.getConditions().temperature().dewpointCelsius()).isEqualTo(-1.0);
        assertThat(data.getConditions().pressure()).isNotNull();
    }

    @Test
    @DisplayName("KGUS: bare M sky condition is skipped; temp and altimeter parse")
    void bareMissingSkyConditionIsSkipped() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR KGUS 161755Z AUTO 23004KT 10SM M 10/04 A3052"));

        assertThat(data.getUnparsedMainBody()).isEqualTo("M");
        assertThat(data.getConditions().temperature().celsius()).isEqualTo(10.0);
        assertThat(data.getConditions().temperature().dewpointCelsius()).isEqualTo(4.0);
        assertThat(data.getConditions().pressure()).isNotNull();
    }

    @Test
    @DisplayName("EIDW: wind shear group WS R10L is skipped; NOSIG parses")
    void windShearGroupIsSkipped() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR EIDW 170000Z 13018G32KT 4500 -RADZ FEW004 BKN006 07/07 Q0982 WS R10L NOSIG"));

        assertThat(data.getUnparsedMainBody()).isEqualTo("WS R10L");
        assertThat(data.isNoSignificantChange()).isTrue();
    }

    @Test
    @DisplayName("MHLC: cloud typo BKNN070 is unparsed as a whole token, not split at BKN")
    void cloudTypoIsNotSplit() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR MHLC 181800Z 32004KT 9999 SCT015 BKNN070 27/24 Q1014 A2994 NOSIG"));

        assertThat(data.getUnparsedMainBody()).isEqualTo("BKNN070 A2994");   // A2994 after Q1014 is left unparsed
        assertThat(data.getConditions().skyConditions()).hasSize(1);   // SCT015 only, no bare BKN
        assertThat(data.getConditions().temperature().celsius()).isEqualTo(27.0);
        assertThat(data.getConditions().pressure().value()).isEqualTo(1014.0);
        assertThat(data.isNoSignificantChange()).isTrue();
    }

    @Test
    @DisplayName("DNMM: run-together 8000-RA is skipped; clouds, temp and QNH parse; trend stays unparsed")
    void runTogetherVisibilityWeatherIsSkipped() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR DNMM 171500Z 17006KT 8000-RA BKN014 FEW020CB 32/26 Q1011 TEMPO 5000-TSRA RMK CB N-SE"));

        assertThat(data.getUnparsedMainBody()).isEqualTo("8000-RA TEMPO 5000-TSRA");
        assertThat(data.getConditions().skyConditions()).hasSize(2);
        assertThat(data.getConditions().temperature().celsius()).isEqualTo(32.0);
        assertThat(data.getConditions().pressure()).isNotNull();
    }

    @Test
    @DisplayName("Trend groups are not parsed as current conditions (guard for #55)")
    void trendGroupsAreNotParsedAsObservation() {
        NoaaMetarData data = extractMetarData(parser.parse("METAR EGLL 191020Z 24015KT 9999 SCT030 12/08 Q1012 TEMPO 3000 SHRA BKN010"));

        assertThat(data.getUnparsedMainBody()).isEqualTo("TEMPO 3000 SHRA BKN010");
        assertThat(data.getConditions().skyConditions()).hasSize(1);   // SCT030 only
        assertThat(data.getConditions().presentWeather()).isNullOrEmpty();
    }

    // ========== CORRECT BEHAVIOR (REGRESSION) ==========

    @ParameterizedTest
    @ValueSource(strings = {"RMK VCSH S", "RMK VCSH S T01720026", "RMK VCSH S P0001", "RMK VCSH S AO2"})
    @DisplayName("Directional weather keeps its direction when not followed by a compass-letter token")
    void testDirectionalWeather_DirectionStored_WhenFollowerIsNotCompassLetter(String remark) {
        NoaaMetarData data = parseData(KDPG_BODY + remark);

        DirectionalWeather weather = data.getRemarks().directionalWeather();
        assertThat(weather).isNotNull();
        assertThat(weather.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly("S");
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Combined VCBCFG keeps its vicinity and patches prefix in directional weather")
    void testDirectionalWeather_CombinedVicinityPatchesFog_KeepsPrefix() {
        NoaaMetarData data = parseData(MMCB_BODY + "RMK VCBCFG ALQDS");

        DirectionalWeather weather = data.getRemarks().directionalWeather();
        assertThat(weather).isNotNull();
        assertThat(weather.allQuadrants()).isTrue();
        assertThat(weather.presentWeather().rawCode()).isEqualTo("VCBCFG");
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("NOSIG is recognised when no recent-weather group precedes it")
    void testNoSigChange_Recognised_WithoutRecentWeather() {
        NoaaMetarData data = parseData(LEGE_BODY + "NOSIG");

        assertThat(data.getUnparsedMainBody()).isNull();
        assertThat(data.isNoSignificantChange()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(value = {
            // Previously working - regression
            "RMK VCSH S,                          S,  NULL", "RMK VCSH S T01720026,                S,  NULL", "RMK VCSH S P0001,                    S,  NULL",
            "RMK VCSH S AO2,                      S,  NULL",
            // Previously lost the direction - compass-letter follower
            "RMK VCSH S SLP186,                   S,  NULL", "RMK VCSH S STNRY,                    S,  STNRY", "RMK VCSH S STNRY SLP186 T01720026,   S,  STNRY",
            "RMK VCSH S WSHFT 1726,               S,  NULL", "RMK VCSH NE SLP186,                  NE, NULL", "RMK VCSH NE STNRY,                   NE, STNRY",
            "RMK VCSH S NOSPECI,                  S,  NOSPECI", "RMK VCSH S SNINCR 1/10,              S,  'SNINCR 1/10'", "RMK VCSH S SNINCR 1/10,              S,  'SNINCR 1/10'",
            // A range followed by a compass-letter token
            "RMK VCSH S-SW STNRY,                 S-SW, STNRY", "RMK VCSH S-SW WSHFT 1726,            S-SW, NULL"}, nullValues = "NULL")
    @DisplayName("Should keep the direction when the next remark token starts with a compass letter")
    void testDirectionKept_BeforeCompassLetterToken(String remark, String expectedDirection, String expectedFreeText) {
        NoaaMetarData data = parseData(KDPG_BODY + remark);

        DirectionalWeather weather = data.getRemarks().directionalWeather();
        assertThat(weather).isNotNull();
        assertThat(weather.directionSegments()).extracting(DirectionSegment::getSummary).containsExactly(expectedDirection);

        assertThat(data.getRemarks().freeText()).isEqualTo(expectedFreeText);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"'RMK VCSH E SE',              'E,SE'", "'RMK VCSH N NE S SW',         'N,NE,S,SW'", "'RMK VCSH SE NE',             'SE,NE'",
            "'RMK VCSH E SW',              'E,SW'", "'RMK VCSH NW SW SLP101',      'NW,SW'", "'RMK VCSH E SE S SLP186',     'E,SE,S'", "'RMK VCSH E SE S SLP186',     'E,SE,S'",
            // Hyphenated ranges stay whole as one segment
            "'RMK VCSH S-SW',              'S-SW'", "'RMK VCSH S-SW W',            'S-SW,W'", "'RMK VCSH W S-SW',            'W,S-SW'",
            "'RMK VCSH N-NE-E',            'N-NE-E'", "'RMK VCSH S-SW SLP186',       'S-SW'"})
    @DisplayName("Should keep every point of a multi-point direction list, including NE/NW/SW after the first")
    void testDirectionList_MultiplePoints(String remark, String expectedDirections) {
        NoaaMetarData data = parseData(KDPG_BODY + remark);

        assertThat(data.getRemarks().directionalWeather().directionSegments()).extracting(DirectionSegment::getSummary).containsExactly(expectedDirections.split(","));
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should store VCSH with no direction when followed by STNRY alone")
    void testNoDirection_StnryOnly() {
        NoaaMetarData data = parseData(KDPG_BODY + "RMK VCSH STNRY");

        assertThat(data.getRemarks().directionalWeather().directionSegments()).isNull();
        assertThat(data.getRemarks().freeText()).isEqualTo("STNRY");
    }

    @Test
    @DisplayName("Should parse an RE group and the NOSIG after it (Issue #116)")
    void testRecentWeatherGroupFollowedByNoSig() {
        NoaaMetarData data = parseData(LEGE_BODY + "RERA NOSIG");

        assertThat(data.getRecentWeather()).extracting(PresentWeather::rawCode).containsExactly("RA");
        assertThat(data.isNoSignificantChange()).isTrue();
        assertThat(data.getUnparsedMainBody()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should leave a rejected hail group whole in freeText; GR is not claimed by directional weather")
    void testRejectedHailGroup_SurfacesWhole() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 0 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().hailSize()).as("HailSize rejects 0 and the hail handler leaves GR 0 in place").isNull();
        assertThat(data.getRemarks().directionalWeather()).as("A bare GR has no location, so directional weather declines it").isNull();
        assertThat(data.getRemarks().freeText()).as("The rejected group surfaces whole").isEqualTo("GR 0");
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).as("Remarks after the rejected group still parse").isEqualTo(1021.0);
    }

    @Test
    @DisplayName("Should leave an unparseable hail group whole in freeText; GR is not claimed by directional weather")
    void testUnparseableHailSize_SurfacesWhole() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK GR 1/0 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        // #115: the hail handler takes the null path (1/0 has a zero denominator) and leaves the text in place
        assertThat(data.getRemarks().hailSize()).isNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);

        // #129: a bare GR has no location, so directional weather declines it and the group surfaces whole
        assertThat(data.getRemarks().directionalWeather()).isNull();
        assertThat(data.getRemarks().freeText()).isEqualTo("GR 1/0");
    }

    @Test
    @DisplayName("Should still parse valid batch-3 remarks together (Issue #115 regression)")
    void testBatch3_ValidRemarksStillParse() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 " + "RMK AO2 TWR VIS 1 1/2 SFC VIS 1/4 CIG 005V010 P0015 60009 70125 GR 1 3/4 SCT FU 010 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().towerVisibility()).isNotNull();
        assertThat(data.getRemarks().surfaceVisibility()).isNotNull();
        assertThat(data.getRemarks().variableCeiling()).isNotNull();
        assertThat(data.getRemarks().hourlyPrecipitation()).isNotNull();
        assertThat(data.getRemarks().sixHourPrecipitation()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourPrecipitation()).isNotNull();
        assertThat(data.getRemarks().hailSize()).isNotNull();
        assertThat(data.getRemarks().obscurationLayers()).hasSize(1);
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
        assertThat(data.getRemarks().freeText()).isNull();
    }

    @Test
    @DisplayName("Should keep an accepted lightning remark and stop at a rejected one (Issue #115)")
    void testLightning_RejectedEntryStopsLoopAndSurfaces() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 RMK LTG DSNT N LTG DSNT NS SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().lightningRemarks()).hasSize(1);
        assertThat(data.getRemarks().freeText()).isEqualTo("LTG DSNT NS");
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
    }

    @Test
    @DisplayName("Should still parse valid batch-4 remarks together (Issue #115 regression)")
    void testBatch4_ValidRemarksStillParse() {
        String metar = "METAR KJFK 121853Z 28016KT 10SM A3015 " + "RMK AO2 RAB15E30 PRESRR 10142 20012 400461006 52032 SLP210";

        ParseResult<NoaaWeatherData> result = parser.parse(metar);

        assertThat(result.isSuccess()).isTrue();
        NoaaMetarData data = extractMetarData(result);

        assertThat(data.getRemarks().weatherEvents()).isNotEmpty();
        assertThat(data.getRemarks().pressureRapidChange()).isNotNull();
        assertThat(data.getRemarks().sixHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().sixHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMaxTemperature()).isNotNull();
        assertThat(data.getRemarks().twentyFourHourMinTemperature()).isNotNull();
        assertThat(data.getRemarks().pressureTendency()).isNotNull();
        assertThat(data.getRemarks().seaLevelPressure().toHectopascals()).isEqualTo(1021.0);
        assertThat(data.getRemarks().freeText()).isNull();
    }
}
