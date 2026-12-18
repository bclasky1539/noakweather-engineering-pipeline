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

import weather.exception.InvalidObservationException;
import weather.model.enums.SkyCoverage;

import java.util.EnumSet;
import java.util.Set;

/**
 * One cloud layer from a ceilometer remark, e.g. "SCT 3400FT" in
 * "CLD FROM CEILOMETER RWY 30 SCT 3400FT" (#59).
 * <p>
 * The height is reported directly in feet, not in hundreds of feet as in the
 * main-body sky condition group.
 *
 * @param coverage   layer coverage: FEW, SCATTERED, BROKEN or OVERCAST
 * @param heightFeet layer height in feet, as reported (0 to 99999)
 */
public record CeilometerLayer(SkyCoverage coverage, int heightFeet) {

    /**
     * Highest height the remark can encode (five digits).
     */
    public static final int MAX_HEIGHT_FEET = 99_999;

    private static final Set<SkyCoverage> LAYER_COVERAGES =
            EnumSet.of(SkyCoverage.FEW, SkyCoverage.SCATTERED, SkyCoverage.BROKEN, SkyCoverage.OVERCAST);

    public CeilometerLayer {
        if (coverage == null || !LAYER_COVERAGES.contains(coverage)) {
            throw new InvalidObservationException("CeilometerLayer.coverage",
                    coverage == null ? null : coverage.name(),
                    "Ceilometer layer coverage must be FEW, SCT, BKN or OVC");
        }
        if (heightFeet < 0 || heightFeet > MAX_HEIGHT_FEET) {
            throw new InvalidObservationException("CeilometerLayer.heightFeet", String.valueOf(heightFeet),
                    "Ceilometer layer height must be between 0 and " + MAX_HEIGHT_FEET + " feet");
        }
    }

    /**
     * @return the layer height in metres, rounded to the nearest metre
     */
    public int getHeightMetres() {
        return (int) Math.round(heightFeet * 0.3048);
    }

    /**
     * @return the layer as written in the remark, e.g. "SCT 3400FT"
     */
    public String toMetarCode() {
        return coverageCode() + " " + heightFeet + "FT";
    }

    /**
     * @return a readable summary, e.g. "Scattered at 3400 ft"
     */
    public String getSummary() {
        return coverageName() + " at " + heightFeet + " ft";
    }

    private String coverageCode() {
        return switch (coverage) {
            case FEW -> "FEW";
            case SCATTERED -> "SCT";
            case BROKEN -> "BKN";
            default -> "OVC";
        };
    }

    private String coverageName() {
        return switch (coverage) {
            case FEW -> "Few";
            case SCATTERED -> "Scattered";
            case BROKEN -> "Broken";
            default -> "Overcast";
        };
    }
}
