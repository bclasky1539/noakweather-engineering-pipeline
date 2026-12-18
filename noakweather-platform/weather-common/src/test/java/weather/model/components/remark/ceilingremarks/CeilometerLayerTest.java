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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import weather.exception.InvalidObservationException;
import weather.model.enums.SkyCoverage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CeilometerLayerTest {

    @ParameterizedTest
    @CsvSource({"FEW, 3500, FEW 3500FT", "SCATTERED, 3400, SCT 3400FT", "BROKEN, 6900, BKN 6900FT", "OVERCAST, 200, OVC 200FT"})
    void testToMetarCode(SkyCoverage coverage, int heightFeet, String expected) {
        assertThat(new CeilometerLayer(coverage, heightFeet).toMetarCode()).isEqualTo(expected);
    }

    @Test
    void testHeightMetresAndSummary() {
        CeilometerLayer layer = new CeilometerLayer(SkyCoverage.SCATTERED, 3400);

        assertThat(layer.getHeightMetres()).isEqualTo(1036);
        assertThat(layer.getSummary()).isEqualTo("Scattered at 3400 ft");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, CeilometerLayer.MAX_HEIGHT_FEET})
    void testHeightBoundaries_Accepted(int heightFeet) {
        assertThat(new CeilometerLayer(SkyCoverage.FEW, heightFeet).heightFeet()).isEqualTo(heightFeet);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, CeilometerLayer.MAX_HEIGHT_FEET + 1})
    void testHeightOutOfRange_Rejected(int heightFeet) {
        assertThatThrownBy(() -> new CeilometerLayer(SkyCoverage.FEW, heightFeet))
                .isInstanceOf(InvalidObservationException.class)
                .hasFieldOrPropertyWithValue("component", "CeilometerLayer.heightFeet");
    }

    @ParameterizedTest
    @EnumSource(value = SkyCoverage.class, names = {"FEW", "SCATTERED", "BROKEN", "OVERCAST"}, mode = EnumSource.Mode.EXCLUDE)
    void testNonLayerCoverage_Rejected(SkyCoverage coverage) {
        assertThatThrownBy(() -> new CeilometerLayer(coverage, 3400))
                .isInstanceOf(InvalidObservationException.class)
                .hasFieldOrPropertyWithValue("component", "CeilometerLayer.coverage");
    }

    @Test
    void testNullCoverage_Rejected() {
        assertThatThrownBy(() -> new CeilometerLayer(null, 3400))
                .isInstanceOf(InvalidObservationException.class)
                .hasFieldOrPropertyWithValue("component", "CeilometerLayer.coverage");
    }

    @ParameterizedTest
    @CsvSource({"FEW, Few at 3500 ft", "SCATTERED, Scattered at 3500 ft", "BROKEN, Broken at 3500 ft", "OVERCAST, Overcast at 3500 ft"})
    void testGetSummary(SkyCoverage coverage, String expected) {
        assertThat(new CeilometerLayer(coverage, 3500).getSummary()).isEqualTo(expected);
    }
}
