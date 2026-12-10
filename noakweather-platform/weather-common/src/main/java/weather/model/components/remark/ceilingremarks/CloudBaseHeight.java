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

/**
 * Height of the lowest cloud base, reported in the remarks section by stations
 * in the Russian region and CIS as {@code QBBhhh}, in whole metres.
 * <p>
 * This is the base of the lowest cloud of any amount, not a ceiling (the lowest
 * broken or overcast layer), though the two often coincide in low cloud and fog.
 * <p>
 * The value is above aerodrome level and is reported in metres, unlike the
 * main-body cloud layers, which use hundreds of feet. The metres value is
 * stored as reported; feet are derived.
 * <p>
 * Example: {@code QBB150} - cloud base 150 m (492 ft)
 *
 * @param heightMetres cloud base height in metres, 0-999
 * @author bclasky1539
 */
public record CloudBaseHeight(Integer heightMetres) {

    /**
     * Lowest value the three-digit group can carry
     */
    public static final int MIN_METRES = 0;

    /**
     * Highest value the three-digit group can carry
     */
    public static final int MAX_METRES = 999;

    /**
     * Feet per metre
     */
    public static final double FEET_PER_METRE = 3.28084;

    private static final String FIELD = "CloudBaseHeight";

    /**
     * Compact constructor with validation.
     */
    public CloudBaseHeight {
        if (heightMetres == null) {
            throw new IllegalArgumentException("Cloud base heightMetres cannot be null");
        }
        if (heightMetres < MIN_METRES || heightMetres > MAX_METRES) {
            throw new InvalidObservationException(FIELD + ".heightMetres", String.valueOf(heightMetres), String.format("Cloud base out of range (%d-%d m)", MIN_METRES, MAX_METRES));
        }
    }

    // ==================== Factory Methods ====================

    /**
     * Create a cloud base from a height in metres.
     *
     * @param heightMetres cloud base height in metres
     * @return CloudBaseHeight instance
     */
    public static CloudBaseHeight ofMetres(int heightMetres) {
        return new CloudBaseHeight(heightMetres);
    }

    /**
     * Create a cloud base from the digit group of a METAR remark.
     *
     * @param metresDigits the three height digits (for example "150")
     * @return CloudBaseHeight instance
     */
    public static CloudBaseHeight fromMetarGroup(String metresDigits) {
        return new CloudBaseHeight(Integer.parseInt(metresDigits));
    }

    // ==================== Conversion Methods ====================

    /**
     * @return cloud base height in feet, rounded to the nearest foot
     */
    public int getHeightFeet() {
        return (int) Math.round(heightMetres * FEET_PER_METRE);
    }

    // ==================== Formatting Methods ====================

    /**
     * @return the METAR remark form, for example "QBB150"
     */
    public String toMetarCode() {
        return String.format("QBB%03d", heightMetres);
    }

    /**
     * @return a readable summary, for example "Cloud base 150 m (492 ft)"
     */
    public String getSummary() {
        return String.format("Cloud base %d m (%d ft)", heightMetres, getHeightFeet());
    }
}
