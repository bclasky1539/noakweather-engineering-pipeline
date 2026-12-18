/*
 * NoakWeather Engineering Pipeline(TM) is a multi-source weather data engineering platform
 * Copyright (C) 2025=2026 bclasky1539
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
package weather.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import weather.model.components.*;
import weather.model.enums.SkyCoverage;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for NoaaMetarData class.
 * <p>
 * Tests METAR-specific functionality only.
 * Base class functionality (including conditions) is tested in NoaaWeatherDataTest.
 *
 * @author bclasky1539
 *
 */
class NoaaMetarDataTest {

    // ========== CONSTRUCTOR TESTS ==========

    @Test
    @DisplayName("Should create NoaaMetarData with default constructor")
    void testDefaultConstructor() {
        NoaaMetarData data = new NoaaMetarData();

        assertThat(data.getReportType()).isEqualTo("METAR");
        assertThat(data.getSkyConditions()).isNotNull().isEmpty();
        assertThat(data.getRunwayVisualRange()).isNotNull().isEmpty();
        assertThat(data.isNoSignificantChange()).isFalse();
        assertThat(data.getConditions()).isNotNull();
    }

    @Test
    @DisplayName("Should create NoaaMetarData with parameterized constructor")
    void testParameterizedConstructor() {
        Instant now = Instant.now();
        NoaaMetarData data = new NoaaMetarData("KJFK", now);

        assertThat(data.getStationId()).isEqualTo("KJFK");
        assertThat(data.getObservationTime()).isEqualTo(now);
        assertThat(data.getReportType()).isEqualTo("METAR");
        assertThat(data.getConditions()).isNotNull();
    }

    // ========== CONDITIONS TESTS (Inherited) ==========
    // Note: Detailed conditions tests are in NoaaWeatherDataTest
    // These tests just verify the inheritance works correctly

    @Test
    @DisplayName("Should set and get weather conditions (inherited)")
    void testSetAndGetConditions() {
        NoaaMetarData data = new NoaaMetarData();

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(Wind.of(280, 16, "KT"))
                .visibility(Visibility.statuteMiles(10.0))
                .temperature(Temperature.ofCurrent(22.0, 12.0))
                .pressure(Pressure.inchesHg(30.15))
                .build();

        data.setConditions(conditions);

        assertThat(data.getConditions()).isEqualTo(conditions);
    }

    @Test
    @DisplayName("Should get wind from conditions (inherited)")
    void testGetWind() {
        NoaaMetarData data = new NoaaMetarData();
        Wind wind = Wind.of(280, 16, "KT");

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(wind)
                .build();
        data.setConditions(conditions);

        assertThat(data.getWind()).isEqualTo(wind);
    }

    @Test
    @DisplayName("Should get visibility from conditions (inherited)")
    void testGetVisibility() {
        NoaaMetarData data = new NoaaMetarData();
        Visibility visibility = Visibility.statuteMiles(10.0);

        WeatherConditions conditions = WeatherConditions.builder()
                .visibility(visibility)
                .build();
        data.setConditions(conditions);

        assertThat(data.getVisibility()).isEqualTo(visibility);
    }

    @Test
    @DisplayName("Should get sky conditions from conditions (inherited)")
    void testGetSkyConditions() {
        NoaaMetarData data = new NoaaMetarData();
        SkyCondition skyCondition = SkyCondition.of(SkyCoverage.BROKEN, 5000);

        WeatherConditions conditions = WeatherConditions.builder()
                .skyConditions(List.of(skyCondition))
                .build();
        data.setConditions(conditions);

        assertThat(data.getSkyConditions()).hasSize(1);
        assertThat(data.getSkyConditions().get(0)).isEqualTo(skyCondition);
    }

    @Test
    @DisplayName("Should get temperature from conditions (inherited)")
    void testGetTemperature() {
        NoaaMetarData data = new NoaaMetarData();
        Temperature temperature = Temperature.ofCurrent(22.0, 12.0);

        WeatherConditions conditions = WeatherConditions.builder()
                .temperature(temperature)
                .build();
        data.setConditions(conditions);

        assertThat(data.getTemperature()).isEqualTo(temperature);
    }

    @Test
    @DisplayName("Should get pressure from conditions (inherited)")
    void testGetPressure() {
        NoaaMetarData data = new NoaaMetarData();
        Pressure pressure = Pressure.inchesHg(30.15);

        WeatherConditions conditions = WeatherConditions.builder()
                .pressure(pressure)
                .build();
        data.setConditions(conditions);

        assertThat(data.getPressure()).isEqualTo(pressure);
    }

    // ========== METAR-SPECIFIC FIELD TESTS ==========

    @Test
    @DisplayName("Should set and get no significant change")
    void testSetAndGetNoSignificantChange() {
        NoaaMetarData data = new NoaaMetarData();

        data.setNoSignificantChange(true);

        assertThat(data.isNoSignificantChange()).isTrue();
    }

    @Test
    void testSeaState() {
        NoaaMetarData data = new NoaaMetarData();
        SeaState seaState = SeaState.fromMetarGroup("13", null, "9");

        assertThat(data.getSeaState()).isNull();
        data.setSeaState(seaState);
        assertThat(data.getSeaState()).isEqualTo(seaState);
    }

    // ========== UTILITY METHOD TESTS (METAR-Specific) ==========

    @Test
    @DisplayName("Should get minimum RVR feet")
    void testGetMinimumRvrFeet() {
        NoaaMetarData data = new NoaaMetarData();
        data.addRunwayVisualRange(RunwayVisualRange.of("04L", 2200));
        data.addRunwayVisualRange(RunwayVisualRange.of("04R", 1800));
        data.addRunwayVisualRange(RunwayVisualRange.of("22L", 3000));

        assertThat(data.getMinimumRvrFeet()).isEqualTo(1800);
    }

    @Test
    @DisplayName("Should get RVR for specific runway")
    void testGetRvrForRunway_Found() {
        NoaaMetarData data = new NoaaMetarData();
        RunwayVisualRange rvr04L = RunwayVisualRange.of("04L", 2200);
        RunwayVisualRange rvr04R = RunwayVisualRange.of("04R", 1800);

        data.addRunwayVisualRange(rvr04L);
        data.addRunwayVisualRange(rvr04R);

        assertThat(data.getRvrForRunway("04L")).isEqualTo(rvr04L);
        assertThat(data.getRvrForRunway("04R")).isEqualTo(rvr04R);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "NULL, null runway ID",
            "'', empty runway ID",
            "22R, not found runway ID"
    }, nullValues = "NULL")
    @DisplayName("Should return null for invalid runway IDs")
    void testGetRvrForRunway_InvalidRunwayIds(String runwayId) {
        NoaaMetarData data = new NoaaMetarData();
        data.addRunwayVisualRange(RunwayVisualRange.of("04L", 2200));

        assertThat(data.getRvrForRunway(runwayId)).isNull();
    }

    // ========== OVERRIDE METHOD TESTS ==========

    @Test
    @DisplayName("Should return METAR as data type")
    void testGetDataType() {
        NoaaMetarData data = new NoaaMetarData();

        assertThat(data.getDataType()).isEqualTo("METAR");
    }

    @Test
    @DisplayName("Should generate summary with all conditions")
    void testGetSummary_Complete() {
        NoaaMetarData data = new NoaaMetarData("KJFK", Instant.now());

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(Wind.ofWithGusts(280, 16, 25, "KT"))
                .visibility(Visibility.statuteMiles(10.0))
                .temperature(Temperature.ofCurrent(22.0, 12.0))
                .pressure(Pressure.inchesHg(30.15))
                .build();
        data.setConditions(conditions);

        String summary = data.getSummary();

        assertThat(summary).contains("METAR", "KJFK", "Wind:", "Vis:", "Temp:", "Dew:", "Press:");
    }

    @Test
    @DisplayName("Should generate minimal summary")
    void testGetSummary_Minimal() {
        NoaaMetarData data = new NoaaMetarData("KJFK", Instant.now());

        String summary = data.getSummary();

        assertThat(summary).contains("METAR", "KJFK");
    }

    @Test
    @DisplayName("Should generate toString with all fields")
    void testToString() {
        NoaaMetarData data = new NoaaMetarData("KJFK", Instant.now());

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(Wind.of(280, 16, "KT"))
                .visibility(Visibility.statuteMiles(10.0))
                .temperature(Temperature.ofCurrent(22.0, 12.0))
                .pressure(Pressure.inchesHg(30.15))
                .skyConditions(List.of(SkyCondition.of(SkyCoverage.FEW, 25000)))
                .build();
        data.setConditions(conditions);

        data.addRunwayVisualRange(RunwayVisualRange.of("04L", 2200));

        String toString = data.toString();

        assertThat(toString).contains("NoaaMetarData", "KJFK", "wind=", "skyCond=1", "rvr=1");
    }

    // ========== EQUALS AND HASHCODE TESTS ==========

    @Test
    @DisplayName("Should be equal when all fields match")
    void testEquals_EqualObjects() {
        Instant now = Instant.now();

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(Wind.of(280, 16, "KT"))
                .visibility(Visibility.statuteMiles(10.0))
                .temperature(Temperature.ofCurrent(22.0, 12.0))
                .pressure(Pressure.inchesHg(30.15))
                .skyConditions(List.of(SkyCondition.of(SkyCoverage.FEW, 25000)))
                .build();

        NoaaMetarData data1 = new NoaaMetarData("KJFK", now);
        data1.setRawText("METAR KJFK 191651Z");
        data1.setConditions(conditions);
        data1.setNoSignificantChange(true);

        NoaaMetarData data2 = new NoaaMetarData("KJFK", now);
        data2.setRawText("METAR KJFK 191651Z");
        data2.setConditions(conditions);
        data2.setNoSignificantChange(true);

        assertThat(data1).isEqualTo(data2);
        assertThat(data2).isEqualTo(data1);
    }

    @Test
    @DisplayName("Should not be equal when station ID differs")
    void testEquals_DifferentStationId() {
        Instant now = Instant.now();

        NoaaMetarData data1 = new NoaaMetarData("KJFK", now);
        NoaaMetarData data2 = new NoaaMetarData("KLGA", now);

        assertThat(data1).isNotEqualTo(data2);
    }

    @Test
    @DisplayName("Should not be equal when conditions differ")
    void testEquals_DifferentConditions() {
        Instant now = Instant.now();

        WeatherConditions conditions1 = WeatherConditions.builder()
                .wind(Wind.of(280, 16, "KT"))
                .build();

        WeatherConditions conditions2 = WeatherConditions.builder()
                .wind(Wind.of(290, 20, "KT"))
                .build();

        NoaaMetarData data1 = new NoaaMetarData("KJFK", now);
        data1.setConditions(conditions1);

        NoaaMetarData data2 = new NoaaMetarData("KJFK", now);
        data2.setConditions(conditions2);

        assertThat(data1).isNotEqualTo(data2);
    }

    @Test
    @DisplayName("Should not be equal when METAR-specific fields differ")
    void testEquals_DifferentMetarFields() {
        Instant now = Instant.now();

        NoaaMetarData data1 = new NoaaMetarData("KJFK", now);
        data1.setNoSignificantChange(true);

        NoaaMetarData data2 = new NoaaMetarData("KJFK", now);
        data2.setNoSignificantChange(false);

        assertThat(data1).isNotEqualTo(data2);
    }

    @Test
    @DisplayName("Should not be equal when compared with null")
    void testEquals_WithNull() {
        NoaaMetarData data = new NoaaMetarData("KJFK", Instant.now());

        assertThat(data).isNotEqualTo(null);
    }

    @Test
    @DisplayName("Should have consistent hashCode")
    void testHashCode_Consistency() {
        NoaaMetarData data = new NoaaMetarData("KJFK", Instant.now());

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(Wind.of(280, 16, "KT"))
                .build();
        data.setConditions(conditions);
        data.setNoSignificantChange(true);

        int hash1 = data.hashCode();
        int hash2 = data.hashCode();

        assertThat(hash1).isEqualTo(hash2);
    }

    @Test
    @DisplayName("Should have same hashCode for equal objects")
    void testHashCode_EqualObjects() {
        Instant now = Instant.now();

        WeatherConditions conditions = WeatherConditions.builder()
                .wind(Wind.of(280, 16, "KT"))
                .build();

        NoaaMetarData data1 = new NoaaMetarData("KJFK", now);
        data1.setConditions(conditions);
        data1.setNoSignificantChange(true);

        NoaaMetarData data2 = new NoaaMetarData("KJFK", now);
        data2.setConditions(conditions);
        data2.setNoSignificantChange(true);

        assertThat(data1).hasSameHashCodeAs(data2);
    }

    // ========== SERIALIZATION TESTS ==========

    @ParameterizedTest
    @ValueSource(strings = {
            "peakWind", "windShift", "pressureRapidChange", "icing",
            "automatedStation", "seaLevelPressure", "hourlyPrecipitation",
            "sixHourMaxTemp", "sixHourMinTemp", "twentyFourHourMaxTemp",
            "twentyFourHourMinTemp", "threeHourPressureTendency"
    })
    @DisplayName("Should not write top-level copies of remark values to JSON - Issue #217")
    void testJson_NoTopLevelRemarkCopies(String key) throws JsonProcessingException {
        // Same mapper setup as S3UploadService, which writes the Bronze layer
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        NoaaMetarData data = new NoaaMetarData("KJFK", Instant.parse("2026-11-24T18:51:00Z"));

        JsonNode root = mapper.readTree(mapper.writeValueAsString(data));

        assertThat(root.has("stationId")).as("sanity check: root-level keys are present").isTrue();
        assertThat(root.has(key)).as(key).isFalse();
    }
}
