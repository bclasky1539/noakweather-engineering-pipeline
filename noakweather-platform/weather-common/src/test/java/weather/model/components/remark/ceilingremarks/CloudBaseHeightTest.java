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
package weather.model.components.remark.ceilingremarks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import weather.exception.InvalidObservationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link CloudBaseHeight}, the QBB cloud base remark.
 *
 * @author bclasky1539
 */
class CloudBaseHeightTest {

    // ==================== Construction ====================

    @Test
    @DisplayName("ofMetres stores the height in metres")
    void testOfMetres_StoresHeight() {
        CloudBaseHeight cloudBase = CloudBaseHeight.ofMetres(150);

        assertThat(cloudBase.heightMetres()).isEqualTo(150);
    }

    @ParameterizedTest(name = "{0} -> {1} m")
    @CsvSource({"080, 80",   // UEEE 071800Z
            "120, 120",  // UEEE 080000Z
            "150, 150",  // UEEE 091200Z
            "000, 0", "999, 999"})
    @DisplayName("fromMetarGroup parses the three height digits, including leading zeros")
    void testFromMetarGroup_ParsesDigits(String digits, int expectedMetres) {
        assertThat(CloudBaseHeight.fromMetarGroup(digits).heightMetres()).isEqualTo(expectedMetres);
    }

    @ParameterizedTest(name = "{0} m")
    @ValueSource(ints = {CloudBaseHeight.MIN_METRES, CloudBaseHeight.MAX_METRES})
    @DisplayName("accepts the limits of the three-digit group")
    void testConstruction_AcceptsLimits(int metres) {
        assertThat(CloudBaseHeight.ofMetres(metres).heightMetres()).isEqualTo(metres);
    }

    // ==================== Validation ====================

    @ParameterizedTest(name = "{0} m")
    @ValueSource(ints = {-1, 1000})
    @DisplayName("rejects a height outside 0-999 m")
    void testConstruction_OutOfRange_Throws(int metres) {
        assertThatThrownBy(() -> CloudBaseHeight.ofMetres(metres)).isInstanceOf(InvalidObservationException.class).hasMessageContaining("Cloud base out of range");
    }

    @Test
    @DisplayName("rejects a null height")
    void testConstruction_NullHeight_Throws() {
        assertThatThrownBy(() -> new CloudBaseHeight(null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cannot be null");
    }

    // ==================== Conversion ====================

    @ParameterizedTest(name = "{0} m -> {1} ft")
    @CsvSource({"80, 262", "120, 394", "150, 492", "0, 0", "999, 3278"})
    @DisplayName("getHeightFeet converts metres to the nearest foot")
    void testGetHeightFeet_Converts(int metres, int expectedFeet) {
        assertThat(CloudBaseHeight.ofMetres(metres).getHeightFeet()).isEqualTo(expectedFeet);
    }

    // ==================== Formatting ====================

    @ParameterizedTest(name = "{0} m -> {1}")
    @CsvSource({"80, QBB080", "150, QBB150", "0, QBB000"})
    @DisplayName("toMetarCode restores the three-digit METAR form")
    void testToMetarCode_PadsToThreeDigits(int metres, String expected) {
        assertThat(CloudBaseHeight.ofMetres(metres).toMetarCode()).isEqualTo(expected);
    }

    @Test
    @DisplayName("getSummary shows metres and feet")
    void testGetSummary() {
        assertThat(CloudBaseHeight.ofMetres(150).getSummary()).isEqualTo("Cloud base 150 m (492 ft)");
    }

    // ==================== Equality ====================

    @Test
    @DisplayName("two cloud bases with the same height are equal")
    void testEquality() {
        assertThat(CloudBaseHeight.fromMetarGroup("080")).isEqualTo(CloudBaseHeight.ofMetres(80));
    }
}
