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
package weather.model.components;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import weather.exception.InvalidObservationException;

import static org.junit.jupiter.api.Assertions.*;

class MinimumVisibilityTest {

    @Test
    void metersFactoryStoresDistanceAndDirection() {
        MinimumVisibility min = MinimumVisibility.meters(250, "SW");

        assertEquals(250.0, min.visibility().distanceValue());
        assertEquals("M", min.visibility().unit());
        assertEquals("SW", min.direction());
    }

    @Test
    void directionMayBeNull() {
        MinimumVisibility min = MinimumVisibility.meters(800, null);

        assertNull(min.direction());
    }

    @ParameterizedTest
    @ValueSource(strings = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"})
    void acceptsEveryCompassPoint(String direction) {
        assertDoesNotThrow(() -> MinimumVisibility.meters(1000, direction));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NDV", "NNE", "X", "sw", ""})
    void rejectsInvalidDirection(String direction) {
        assertThrows(InvalidObservationException.class,
                () -> MinimumVisibility.meters(1000, direction));
    }

    @Test
    void rejectsNonMetricVisibility() {
        Visibility statuteMiles = Visibility.statuteMiles(1);

        assertThrows(InvalidObservationException.class,
                () -> new MinimumVisibility(statuteMiles, "N"));
    }

    @Test
    void rejectsNullVisibility() {
        assertThrows(IllegalArgumentException.class,
                () -> new MinimumVisibility(null, "N"));
    }

    @Test
    void rejectsVisibilityWithoutDistance() {
        Visibility cavok = Visibility.cavok();

        assertThrows(IllegalArgumentException.class,
                () -> new MinimumVisibility(cavok, null));
    }

    @Test
    void summaryWithDirection() {
        assertEquals("250 meters toward SW", MinimumVisibility.meters(250, "SW").getSummary());
    }

    @Test
    void summaryWithoutDirection() {
        assertEquals("800 meters", MinimumVisibility.meters(800, null).getSummary());
    }

    @Test
    void equalityIsByValue() {
        assertEquals(MinimumVisibility.meters(250, "SW"), MinimumVisibility.meters(250, "SW"));
        assertNotEquals(MinimumVisibility.meters(250, "SW"), MinimumVisibility.meters(250, "S"));
    }
}
