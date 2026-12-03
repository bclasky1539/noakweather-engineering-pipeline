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

import weather.exception.InvalidObservationException;

import java.util.Set;

/**
 * Immutable value object for the ICAO minimum visibility group (VNVNVNVNDv).
 * <p>
 * Reported after the prevailing visibility when the minimum visibility differs from it.
 * The distance is always in meters; the direction is one of the eight compass points,
 * or null when no single direction is given.
 * <p>
 * Examples:
 * - "0250SW" → MinimumVisibility(250 m, "SW")
 * - "1100"   → MinimumVisibility(1100 m, null)
 *
 * @param visibility the minimum visibility distance (meters)
 * @param direction  compass point toward which the minimum is observed, or null
 */
public record MinimumVisibility(Visibility visibility, String direction) {

    private static final Set<String> COMPASS_POINTS =
            Set.of("N", "NE", "E", "SE", "S", "SW", "W", "NW");

    public MinimumVisibility {
        if (visibility == null || visibility.distanceValue() == null) {
            throw new IllegalArgumentException("Minimum visibility requires a distance");
        }
        if (!"M".equals(visibility.unit())) {
            throw new InvalidObservationException("MinimumVisibility.unit", visibility.unit(),
                    "Minimum visibility must be in meters");
        }
        if (direction != null && !COMPASS_POINTS.contains(direction)) {
            throw new InvalidObservationException("MinimumVisibility.direction", direction,
                    "Direction must be one of N, NE, E, SE, S, SW, W, NW");
        }
    }

    public static MinimumVisibility meters(double meters, String direction) {
        return new MinimumVisibility(Visibility.meters(meters), direction);
    }

    public String getSummary() {
        String distance = String.format("%.0f meters", visibility.distanceValue());
        return direction != null ? distance + " toward " + direction : distance;
    }
}
