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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import weather.exception.InvalidObservationException;
import weather.model.enums.SkyCoverage;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CeilometerCloudTest {

    @Test
    void testSingleLayer() {
        CeilometerCloud reading = new CeilometerCloud("30", List.of(new CeilometerLayer(SkyCoverage.SCATTERED, 3400)));

        assertThat(reading.isNoCloudDetected()).isFalse();
        assertThat(reading.toMetarCode()).isEqualTo("CLD FROM CEILOMETER RWY 30 SCT 3400FT");
        assertThat(reading.getSummary()).isEqualTo("Ceilometer RWY 30: Scattered at 3400 ft");
    }

    @Test
    void testMultipleLayers_KeepOrder() {
        CeilometerCloud reading = new CeilometerCloud("30", List.of(
                new CeilometerLayer(SkyCoverage.FEW, 1800),
                new CeilometerLayer(SkyCoverage.BROKEN, 6900)));

        assertThat(reading.toMetarCode()).isEqualTo("CLD FROM CEILOMETER RWY 30 FEW 1800FT BKN 6900FT");
        assertThat(reading.getSummary()).isEqualTo("Ceilometer RWY 30: Few at 1800 ft, Broken at 6900 ft");
    }

    @Test
    void testNoCloudDetected() {
        CeilometerCloud reading = CeilometerCloud.noCloudDetected("30");

        assertThat(reading.isNoCloudDetected()).isTrue();
        assertThat(reading.layers()).isEmpty();
        assertThat(reading.toMetarCode()).isEqualTo("CLD FROM CEILOMETER RWY 30 NCD");
        assertThat(reading.getSummary()).isEqualTo("Ceilometer RWY 30: no cloud detected");
    }

    @Test
    void testNullLayers_BecomeEmpty() {
        assertThat(new CeilometerCloud("30", null).isNoCloudDetected()).isTrue();
    }

    @Test
    void testLayers_DefensiveCopyAndUnmodifiable() {
        List<CeilometerLayer> source = new ArrayList<>(List.of(new CeilometerLayer(SkyCoverage.FEW, 3500)));
        CeilometerCloud reading = new CeilometerCloud("30", source);

        source.add(new CeilometerLayer(SkyCoverage.BROKEN, 6900));

        assertThat(reading.layers()).hasSize(1).isUnmodifiable();
    }

    @ParameterizedTest
    @ValueSource(strings = {"30", "12L", "04C", "27R"})
    void testRunway_Accepted(String runway) {
        assertThat(CeilometerCloud.noCloudDetected(runway).runway()).isEqualTo(runway);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"3", "300", "30X", "RWY30", "30 "})
    void testRunway_Rejected(String runway) {
        assertThatThrownBy(() -> CeilometerCloud.noCloudDetected(runway))
                .isInstanceOf(InvalidObservationException.class)
                .hasFieldOrPropertyWithValue("component", "CeilometerCloud.runway");
    }
}
