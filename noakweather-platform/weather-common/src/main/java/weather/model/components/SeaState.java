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

/**
 * Sea surface temperature and state of the sea or significant wave height,
 * reported in the METAR main body by offshore stations (WMO FM 15,
 * ICAO Annex 3 supplementary information), e.g. "W13/H9" or "W12/S3" (#194).
 * <p>
 * The group carries either the state of the sea (WMO code table 3700) or the
 * significant wave height, never both. A value reported as "//" is null.
 *
 * @param seaSurfaceTemperatureCelsius    sea surface temperature in whole degrees Celsius, or null if not reported
 * @param stateOfSea                      state of the sea, WMO code table 3700 (0 calm to 9 phenomenal), or null
 * @param significantWaveHeightDecimetres significant wave height in decimetres, or null
 */
public record SeaState(Integer seaSurfaceTemperatureCelsius, Integer stateOfSea,
                       Integer significantWaveHeightDecimetres) {

    private static final String NOT_REPORTED = "//";

    public SeaState {
        if (seaSurfaceTemperatureCelsius != null
                && (seaSurfaceTemperatureCelsius < -10 || seaSurfaceTemperatureCelsius > 40)) {
            throw new InvalidObservationException("SeaState.seaSurfaceTemperatureCelsius",
                    String.valueOf(seaSurfaceTemperatureCelsius),
                    "Sea surface temperature must be between -10 and 40 degrees Celsius");
        }
        if (stateOfSea != null && (stateOfSea < 0 || stateOfSea > 9)) {
            throw new InvalidObservationException("SeaState.stateOfSea", String.valueOf(stateOfSea),
                    "State of the sea must be a WMO code table 3700 value from 0 to 9");
        }
        if (significantWaveHeightDecimetres != null
                && (significantWaveHeightDecimetres < 0 || significantWaveHeightDecimetres > 999)) {
            throw new InvalidObservationException("SeaState.significantWaveHeightDecimetres",
                    String.valueOf(significantWaveHeightDecimetres),
                    "Significant wave height must be between 0 and 999 decimetres");
        }
        if (stateOfSea != null && significantWaveHeightDecimetres != null) {
            throw new InvalidObservationException("SeaState.stateOfSea", String.valueOf(stateOfSea),
                    "State of the sea and significant wave height cannot both be reported");
        }
    }

    /**
     * Creates a sea state from the parts of the main-body group.
     *
     * @param temperature the temperature part ("13", "M01" or "//")
     * @param state       the state-of-sea digit, "/" or null in the wave height form
     * @param height      the wave height digits, slashes, or null in the state-of-sea form
     * @return the sea state
     */
    public static SeaState fromMetarGroup(String temperature, String state, String height) {
        return new SeaState(parseTemperature(temperature), parseValue(state), parseValue(height));
    }

    /**
     * @return the significant wave height in metres, or null if not reported
     */
    public Double getSignificantWaveHeightMetres() {
        return significantWaveHeightDecimetres == null ? null : significantWaveHeightDecimetres / 10.0;
    }

    /**
     * @return the group as written in the report, e.g. "W13/H9" or "W12/S3"
     */
    public String toMetarCode() {
        return "W" + temperatureCode() + "/" + seaCode();
    }

    private String temperatureCode() {
        if (seaSurfaceTemperatureCelsius == null) {
            return NOT_REPORTED;
        }
        String sign = seaSurfaceTemperatureCelsius < 0 ? "M" : "";
        return sign + String.format("%02d", Math.abs(seaSurfaceTemperatureCelsius));
    }

    private String seaCode() {
        if (stateOfSea != null) {
            return "S" + stateOfSea;
        }
        if (significantWaveHeightDecimetres == null) {
            return "H" + NOT_REPORTED;
        }
        return "H" + significantWaveHeightDecimetres;
    }

    /**
     * @return a readable summary, e.g. "Sea 13°C, significant wave height 0.9 m"
     */
    public String getSummary() {
        String temperature = seaSurfaceTemperatureCelsius == null ? "Sea temperature not reported"
                : "Sea " + seaSurfaceTemperatureCelsius + "°C";
        String sea;
        if (stateOfSea != null) {
            sea = "state of sea " + stateOfSea;
        } else if (significantWaveHeightDecimetres != null) {
            sea = "significant wave height " + getSignificantWaveHeightMetres() + " m";
        } else {
            sea = "sea state not reported";
        }
        return temperature + ", " + sea;
    }

    private static Integer parseTemperature(String temperature) {
        if (temperature == null || temperature.startsWith("/")) {
            return null;
        }
        return temperature.startsWith("M") ? -Integer.parseInt(temperature.substring(1)) : Integer.parseInt(temperature);
    }

    private static Integer parseValue(String value) {
        return value == null || value.startsWith("/") ? null : Integer.valueOf(value);
    }
}
