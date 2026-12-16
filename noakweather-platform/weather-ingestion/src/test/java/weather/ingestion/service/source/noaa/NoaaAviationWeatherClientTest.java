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
package weather.ingestion.service.source.noaa;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import weather.model.WeatherData;
import weather.model.WeatherDataSource;
import weather.model.NoaaWeatherData;
import weather.exception.WeatherServiceException;
import weather.exception.ErrorType;
import weather.ingestion.config.NoaaConfiguration;
import weather.model.enums.ParseIssueKind;
import weather.processing.parser.common.ParseIssue;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.time.Instant;
import java.util.Properties;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.function.Executable;

/**
 * Unit tests for NoaaAviationWeatherClient using WireMock.
 * <p>
 * Updated for TG FTP endpoints - tests raw text file fetching.
 *
 * @author bclasky1539
 *
 */
class NoaaAviationWeatherClientTest {

    private WireMockServer wireMockServer;
    private NoaaAviationWeatherClient client;
    private NoaaConfiguration testConfig;

    @BeforeEach
    void setUp() {
        // Start WireMock server on random port
        wireMockServer = new WireMockServer();
        wireMockServer.start();

        // Configure WireMock
        WireMock.configureFor("localhost", wireMockServer.port());

        // Create configuration pointing to WireMock server
        Properties testProps = new Properties();
        testProps.setProperty("noaa.metar.base.url", "http://localhost:" + wireMockServer.port() + "/metar/stations");
        testProps.setProperty("noaa.taf.base.url", "http://localhost:" + wireMockServer.port() + "/taf/stations");
        testProps.setProperty("noaa.timeout.seconds", "5");
        testProps.setProperty("noaa.retry.attempts", "2");
        testProps.setProperty("noaa.retry.delay.ms", "100");
        testConfig = new NoaaConfiguration(testProps);

        // Create client with test configuration
        client = new NoaaAviationWeatherClient(testConfig);
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
        if (client != null) {
            client.close();
        }
    }

    // ===== Station Code Validation Tests =====

    @Test
    void testValidStationCodes() {
        assertTrue(client.isValidStationCode("KJFK"));
        assertTrue(client.isValidStationCode("KLGA"));
        assertTrue(client.isValidStationCode("EGLL")); // 4 letters
        assertTrue(client.isValidStationCode("LFP")); // 3 letters
        assertTrue(client.isValidStationCode("kjfk")); // lowercase
        assertTrue(client.isValidStationCode("  KJFK  ")); // with whitespace
        // FAA Location Identifiers containing digits (issue #100)
        assertTrue(client.isValidStationCode("K3K3"));
        assertTrue(client.isValidStationCode("K2R9"));
        assertTrue(client.isValidStationCode("K36K"));
        assertTrue(client.isValidStationCode("KT35"));
        assertTrue(client.isValidStationCode("KF46"));
        assertTrue(client.isValidStationCode("KF00"));
        assertTrue(client.isValidStationCode("K1KM"));
        assertTrue(client.isValidStationCode("K1FK")); // digit in 2nd position, 4 chars total
    }

    @Test
    void testInvalidStationCodes() {
        assertFalse(client.isValidStationCode(null));
        assertFalse(client.isValidStationCode(""));
        assertFalse(client.isValidStationCode("  "));
        assertFalse(client.isValidStationCode("KJ")); // too short
        assertFalse(client.isValidStationCode("KJFK1")); // too long (5 chars)
        assertFalse(client.isValidStationCode("KJ-FK")); // special character
        assertFalse(client.isValidStationCode("12345")); // all numbers, leading digit
        assertFalse(client.isValidStationCode("1JFK")); // leading digit, 4 chars
    }

    @Test
    void testInvalidStationCode_ThrowsException() {
        WeatherServiceException exception = assertThrows(WeatherServiceException.class, () -> client.fetchMetar("INVALID123"));

        assertEquals(ErrorType.INVALID_STATION_CODE, exception.getErrorType());
        assertTrue(exception.getMessage().contains("3-4 alphabetic characters"));
    }

    // ========== HEADER LINE PRESERVATION TESTS ==========

    @Test
    void testFetchMetar_HeaderLinePreserved() throws WeatherServiceException {
        String mockResponse = "2026/09/08 16:00\nKCLT 081600Z 27008KT 10SM FEW250 06/M07 A3034 RMK AO2 SLP278";

        stubFor(get(urlEqualTo("/metar/stations/KCLT.TXT")).willReturn(aResponse().withStatus(200).withBody(mockResponse)));

        WeatherData result = client.fetchMetar("KCLT").data();

        assertNotNull(result);
        // The header date should now be preserved in rawData (space-joined),
        // not discarded, so the parser can derive the correct observation year
        assertTrue(result.getRawData().startsWith("2026/09/08 16:00 KCLT"), "Header line should be preserved and space-joined with the METAR body");
    }

    @Test
    void testFetchMetar_NoHeaderLine_UnchangedBehavior() throws WeatherServiceException {
        // No header — just the bare METAR line
        String mockResponse = "KCLT 081600Z 27008KT 10SM FEW250 06/M07 A3034 RMK AO2 SLP278";

        stubFor(get(urlEqualTo("/metar/stations/KCLT.TXT")).willReturn(aResponse().withStatus(200).withBody(mockResponse)));

        WeatherData result = client.fetchMetar("KCLT").data();

        assertNotNull(result);
        assertEquals(mockResponse, result.getRawData(), "With no header present, rawData should be exactly the METAR line, unchanged");
    }

    @Test
    void testFetchMetar_StationLineNotFound_FallsBackToFullResponse() throws WeatherServiceException {
        // Station ID doesn't appear in either line — should hit the fallback branch
        String mockResponse = "2026/09/08 16:00\nSOME OTHER TEXT NOT STARTING WITH KCLT";

        stubFor(get(urlEqualTo("/metar/stations/KCLT.TXT")).willReturn(aResponse().withStatus(200).withBody(mockResponse)));

        WeatherData result = client.fetchMetar("KCLT").data();

        assertNotNull(result);
        // Fallback joins all lines with a space
        assertEquals("2026/09/08 16:00 SOME OTHER TEXT NOT STARTING WITH KCLT", result.getRawData(), "Fallback should join all lines with spaces when station line isn't found");
    }

    // ===== METAR Fetching Tests =====

    @Test
    void testFetchMetar_Success() throws WeatherServiceException {
        // Mock NOAA TG FTP response (raw text format)
        String mockResponse = """
                2025/01/11 14:56
                KCLT 111456Z 27008KT 10SM FEW250 06/M07 A3034 RMK AO2 SLP278 T00561072
                """;

        stubFor(get(urlEqualTo("/metar/stations/KCLT.TXT")).willReturn(aResponse().withStatus(200).withHeader("Content-Type", "text/plain").withBody(mockResponse)));

        // Execute
        WeatherData result = client.fetchMetar("KCLT").data();

        // Verify request
        verify(getRequestedFor(urlEqualTo("/metar/stations/KCLT.TXT")));

        // Verify response
        assertNotNull(result);
        assertEquals(WeatherDataSource.NOAA, result.getSource());
        assertEquals("KCLT", result.getStationId());
        assertEquals("METAR", result.getDataType());
        assertNotNull(result.getRawData());
        assertTrue(result.getRawData().contains("KCLT"));
        assertTrue(result.getRawData().contains("27008KT"));
    }

    @Test
    void testFetchMetar_404NotFound() throws WeatherServiceException {
        // Station file doesn't exist - should return null, not throw exception
        stubFor(get(urlEqualTo("/metar/stations/XXXX.TXT")).willReturn(aResponse().withStatus(404)));

        // Assert
        assertNull(client.fetchMetar("XXXX"), "Should return null when station file not found");
    }

    @Test
    void testFetchMetar_LowercaseConversion() throws WeatherServiceException {
        String mockResponse = "2025/01/11 14:56\nKJFK 111456Z 28016KT";

        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody(mockResponse)));

        // Pass lowercase, should convert to uppercase
        WeatherData result = client.fetchMetar("kjfk").data();

        verify(getRequestedFor(urlEqualTo("/metar/stations/KJFK.TXT")));
        assertNotNull(result);
    }

    // ===== TAF Fetching Tests =====

    @Test
    void testFetchTaf_Success() throws WeatherServiceException {
        String mockResponse = """
                2025/01/11 11:25
                TAF KBUF 111125Z 1112/1212 31012G20KT P6SM BKN030
                     FM111900 30015G25KT P6SM BKN020
                """;

        stubFor(get(urlEqualTo("/taf/stations/KBUF.TXT")).willReturn(aResponse().withStatus(200).withBody(mockResponse)));

        WeatherData result = client.fetchTaf("KBUF").data();

        verify(getRequestedFor(urlEqualTo("/taf/stations/KBUF.TXT")));

        assertNotNull(result);
        assertEquals(WeatherDataSource.NOAA, result.getSource());
        assertEquals("KBUF", result.getStationId());
        assertEquals("TAF", result.getDataType());
        assertTrue(result.getRawData().contains("TAF KBUF"));
    }

    @Test
    void testFetchTaf_InvalidStation() {
        WeatherServiceException exception = assertThrows(WeatherServiceException.class, () -> client.fetchTaf("123"));

        assertEquals(ErrorType.INVALID_STATION_CODE, exception.getErrorType());
    }

    // ===== Parse Issue Tests =====

    @Test
    void testFetchMetar_ReturnsParseIssuesWithTheData() throws WeatherServiceException {
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("2025/01/11 14:56\nKJFK 111456Z 27012KT 10SM FEW250 10/15 A3012")));

        ParsedReport report = client.fetchMetar("KJFK");

        assertNotNull(report);
        assertEquals("KJFK", report.data().getStationId());
        assertEquals(1, report.issues().size());
        ParseIssue issue = report.issues().get(0);
        assertEquals(ParseIssueKind.REJECTED, issue.kind());
        assertEquals("tempDewpoint", issue.handler());
        assertEquals("10/15", issue.text());
    }

    @Test
    void testFetchMetar_CleanReportHasNoIssues() throws WeatherServiceException {
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("2025/01/11 14:56\nKJFK 111456Z 27012KT 10SM FEW250 22/12 A3012")));

        ParsedReport report = client.fetchMetar("KJFK");

        assertNotNull(report);
        assertTrue(report.issues().isEmpty());
    }

    @Test
    void testFetchMetar_NoData_ReturnsNull() throws WeatherServiceException {
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("")));

        assertNull(client.fetchMetar("KJFK"));
    }

    @Test
    void testFetchTaf_ReturnsParseIssuesWithTheData() throws WeatherServiceException {
        stubFor(get(urlEqualTo("/taf/stations/KSAN.TXT")).willReturn(aResponse().withStatus(200).withBody("2026/10/15 17:20\nTAF KSAN 151720Z 1518/1624 40012KT P6SM SKC")));

        ParsedReport report = client.fetchTaf("KSAN");

        assertNotNull(report);
        assertEquals(1, report.issues().size());
        assertEquals("TAF forecast period", report.issues().get(0).section());
        assertEquals("wind", report.issues().get(0).handler());
    }

    @Test
    void testFetchTaf_NoData_ReturnsNull() throws WeatherServiceException {
        stubFor(get(urlEqualTo("/taf/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("")));

        assertNull(client.fetchTaf("KJFK"));
    }

    // ===== Fallback Data Tests =====

    /**
     * HKJK report that fails to parse: no space between the time and wind groups.
     */
    private static final String HKJK_UNPARSEABLE = "HKJK 151530Z06013KT 9999 FEW025 SCT080 23/12 Q1019 NOSIG";

    private NoaaWeatherData fetchHkjk(String body) throws WeatherServiceException {
        stubFor(get(urlEqualTo("/metar/stations/HKJK.TXT")).willReturn(aResponse().withStatus(200).withBody(body)));

        return (NoaaWeatherData) client.fetchMetar("HKJK").data();
    }

    @Test
    void testFetchMetar_Fallback_UsesHeaderTimeAndSetsRawText() throws WeatherServiceException {
        NoaaWeatherData result = fetchHkjk("2026/12/15 15:30\n" + HKJK_UNPARSEABLE + "\n");

        assertEquals("false", result.getMetadata().get("parsed"));
        assertEquals("2026/12/15 15:30 " + HKJK_UNPARSEABLE, result.getRawText());
        assertEquals(Instant.parse("2026-12-15T15:30:00Z"), result.getObservationTime());
        assertEquals("header", result.getMetadata().get("observation_time_source"));
    }

    @Test
    void testFetchMetar_Fallback_NoHeader_UsesFetchTime() throws WeatherServiceException {
        Instant before = Instant.now();
        NoaaWeatherData result = fetchHkjk(HKJK_UNPARSEABLE);
        Instant after = Instant.now();

        assertEquals("false", result.getMetadata().get("parsed"));
        assertEquals(HKJK_UNPARSEABLE, result.getRawText());
        assertNotNull(result.getObservationTime(), "Storage needs a non-null sort key");
        assertFalse(result.getObservationTime().isBefore(before));
        assertFalse(result.getObservationTime().isAfter(after));
        assertEquals("fetch", result.getMetadata().get("observation_time_source"));
    }

    @Test
    void testFetchMetar_Fallback_MalformedHeader_UsesFetchTime() throws WeatherServiceException {
        NoaaWeatherData result = fetchHkjk("2026/02/30 15:30\n" + HKJK_UNPARSEABLE);

        assertEquals("fetch", result.getMetadata().get("observation_time_source"));
        assertNotNull(result.getObservationTime());
    }

    @Test
    void testFetchMetar_Success_NoObservationTimeSource() throws WeatherServiceException {
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("2025/01/11 14:56\nKJFK 111456Z 27012KT 10SM FEW250 22/12 A3012")));

        NoaaWeatherData result = (NoaaWeatherData) client.fetchMetar("KJFK").data();

        assertEquals("true", result.getMetadata().get("parsed"));
        assertEquals(Instant.parse("2025-01-11T14:56:00Z"), result.getObservationTime());
        assertNull(result.getMetadata().get("observation_time_source"), "The success path takes its time from the parser and is unchanged");
    }

    // ===== Header Time Tests (#262) =====

    @Test
    void testHeaderTime_Valid() {
        assertEquals(Instant.parse("2026-12-15T15:30:00Z"), NoaaAviationWeatherClient.headerTime("2026/12/15 15:30\nHKJK 151530Z ..."));
    }

    @Test
    void testHeaderTime_LeadingBlankLinesAndWhitespace() {
        assertEquals(Instant.parse("2026-12-15T15:30:00Z"), NoaaAviationWeatherClient.headerTime("\n   \n  2026/12/15 15:30  \nHKJK 151530Z ..."));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   \n  ",                              // blank lines only
            "HKJK 151530Z06013KT 9999",             // no header, report first
            "SOME TEXT\n2026/12/15 15:30",          // header not on the first non-empty line
            "2026/13/01 15:30\nHKJK",               // month out of range
            "2026/12/15 25:00\nHKJK",               // hour out of range
            "2026/02/30 15:30\nHKJK",               // day not in month (STRICT resolver)
            "2026/12/15\nHKJK",                     // time missing
            "26/12/15 15:30\nHKJK"                  // two-digit year
    })
    void testHeaderTime_MissingOrMalformed_ReturnsNull(String rawText) {
        assertNull(NoaaAviationWeatherClient.headerTime(rawText));
    }

    // ===== Error Handling Tests =====

    @Test
    void testNetworkError_500() {
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(500).withBody("Internal Server Error")));

        WeatherServiceException exception = assertThrows(WeatherServiceException.class, () -> client.fetchMetar("KJFK"));

        assertEquals(ErrorType.NETWORK_ERROR, exception.getErrorType());
        assertTrue(exception.getMessage().contains("Failed to fetch METAR"));
    }

    @Test
    void testFetchTaf_NetworkError_500() {
        stubFor(get(urlEqualTo("/taf/stations/KJFK.TXT")).willReturn(aResponse().withStatus(500)));

        WeatherServiceException exception = assertThrows(WeatherServiceException.class, () -> client.fetchTaf("KJFK"));

        assertEquals(ErrorType.NETWORK_ERROR, exception.getErrorType());
        assertTrue(exception.getMessage().contains("Failed to fetch TAF"));
    }

    @Test
    void testFetchMetar_Interrupted_ThrowsTimeoutAndRestoresInterrupt() {
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("data").withFixedDelay(2000)));

        assertInterruptedFetchThrowsTimeout(() -> client.fetchMetar("KJFK"));
    }

    @Test
    void testFetchTaf_Interrupted_ThrowsTimeoutAndRestoresInterrupt() {
        stubFor(get(urlEqualTo("/taf/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("data").withFixedDelay(2000)));

        assertInterruptedFetchThrowsTimeout(() -> client.fetchTaf("KJFK"));
    }

    /**
     * Run a fetch on an interrupted thread: it must fail with TIMEOUT and leave the
     * interrupt flag set. The flag is read and cleared in one step, so later tests run normally.
     */
    private static void assertInterruptedFetchThrowsTimeout(Executable fetch) {
        Thread.currentThread().interrupt();
        WeatherServiceException exception;
        boolean stillInterrupted;
        try {
            exception = assertThrows(WeatherServiceException.class, fetch);
        } finally {
            stillInterrupted = Thread.interrupted();
        }

        assertEquals(ErrorType.TIMEOUT, exception.getErrorType());
        assertTrue(stillInterrupted, "Interrupt flag should be restored");
    }

    @Test
    void testTimeout() {
        // Delay exceeds configured timeout (5 seconds)
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody("data").withFixedDelay(6000)));

        WeatherServiceException exception = assertThrows(WeatherServiceException.class, () -> client.fetchMetar("KJFK"));

        assertTrue(exception.getErrorType() == ErrorType.TIMEOUT || exception.getErrorType() == ErrorType.NETWORK_ERROR, "Should be TIMEOUT or NETWORK_ERROR");
    }

    // ===== Retry Logic Tests =====

    @Test
    void testRetryOnFailure_EventualSuccess() throws WeatherServiceException {
        // First attempt fails, second succeeds
        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).inScenario("Retry").whenScenarioStateIs("Started").willReturn(aResponse().withStatus(500)).willSetStateTo("First Attempt Failed"));

        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).inScenario("Retry").whenScenarioStateIs("First Attempt Failed").willReturn(aResponse().withStatus(200).withBody("2025/01/11 14:56\nKJFK 111456Z")));

        WeatherData result = client.fetchMetar("KJFK").data();

        assertNotNull(result, "Should succeed after retry");
        verify(2, getRequestedFor(urlEqualTo("/metar/stations/KJFK.TXT")));
    }

    // ===== Custom HttpClient Tests =====

    @Test
    void testCustomHttpClient() {
        HttpClient customClient = HttpClient.newBuilder().build();
        NoaaAviationWeatherClient clientWithCustomHttp = new NoaaAviationWeatherClient(customClient, testConfig);

        assertNotNull(clientWithCustomHttp);
        clientWithCustomHttp.close();
    }

    // ===== Integration Tests =====

    @Test
    void testComplexMetarFormat() throws WeatherServiceException {
        String complexMetar = """
                2025/01/11 14:56
                METAR KJFK 251651Z 28016G28KT 240V310 3/4SM R04R/2200V6000FT
                +TSRA BR FEW015CB SCT025 BKN035 OVC250 22/21 A2990 RMK
                AO2 PK WND 27045/1655 WSHFT 1643 PRESRR RAB25 TSB32 SLP095
                FRQ LTGICCG OHD TS OHD MOV E CB DSNT N AND W P0035 T02220206
                """;

        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody(complexMetar)));

        WeatherData result = client.fetchMetar("KJFK").data();

        assertNotNull(result);
        assertTrue(result.getRawData().contains("+TSRA"));
        assertTrue(result.getRawData().contains("SLP095"));
    }

    @Test
    void testMetarWithMultipleLines() throws WeatherServiceException {
        String multiLineMetar = """
                2025/01/11 14:56
                METAR KJFK 251651Z 28016KT 10SM FEW250 22/12 A3015
                     RMK AO2 SLP210 T02220117
                """;

        stubFor(get(urlEqualTo("/metar/stations/KJFK.TXT")).willReturn(aResponse().withStatus(200).withBody(multiLineMetar)));

        WeatherData result = client.fetchMetar("KJFK").data();

        assertNotNull(result);
        assertTrue(result.getRawData().contains("RMK"));
    }
}
