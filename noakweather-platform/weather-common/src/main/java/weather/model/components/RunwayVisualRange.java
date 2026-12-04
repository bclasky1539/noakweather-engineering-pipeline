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
import weather.utils.ValidationPatterns;

/**
 * Immutable value object representing runway visual range (RVR) conditions.
 * <p>
 * RVR indicates the horizontal distance a pilot can see down the runway,
 * typically reported when visibility is poor. It is measured by
 * transmissometers alongside the runway and is more precise than prevailing
 * visibility.
 * <p>
 * Values are stored as reported, with their unit (#242). A group ending in
 * {@code FT} is in feet (United States, FMH-1); a group without {@code FT} is in
 * metres (ICAO Annex 3, Appendix 3, 4.3.6). The derived feet and metre values
 * convert from the reported unit.
 * <p>
 * Runway surface condition groups that share the {@code Rdd/} prefix, including
 * the {@code CLRD} (contamination cleared) form, are not RVR; see {@link RunwayState}.
 * <p>
 * Format Examples:
 * <p>
 * R04L/2200FT        → Runway 04 Left, 2200 feet
 * R04L/1800V2400FT   → Runway 04 Left, variable 1800-2400 feet
 * R22R/P6000FT       → Runway 22 Right, greater than 6000 feet
 * R04L/M0600FT       → Runway 04 Left, less than 600 feet
 * R04L/2200FT/D      → Runway 04 Left, 2200 feet, decreasing
 * R18/1200V1800FT/U  → Runway 18, variable 1200-1800 feet, increasing
 * R19R/0650N         → Runway 19 Right, 650 metres, no change
 * R24/P1500N         → Runway 24, greater than 1500 metres, no change
 *
 * @param runway       Runway identifier (e.g., "04L", "22R", "18", "09")
 * @param visualRange  Primary visual range value in feet (null if variable)
 * @param variableLow  Lower bound of variable range in feet (null if not variable)
 * @param variableHigh Upper bound of variable range in feet (null if not variable)
 * @param prefix       Prefix modifier: "P" (greater than), "M" (less than), or null
 * @param trend        Trend indicator: "D" (decreasing), "N" (no change), "U" (increasing), or null
 * @param unit         Reported unit: {@link #FEET} or {@link #METRES}
 * @author bclasky1539
 *
 */
public record RunwayVisualRange(
        String runway,
        Integer visualRange,
        Integer variableLow,
        Integer variableHigh,
        String prefix,
        String trend,
        String unit
) {

    /**
     * RVR reported in feet: the group ends in FT.
     */
    public static final String FEET = "FT";

    /**
     * RVR reported in metres: the group has no FT (ICAO).
     */
    public static final String METRES = "M";

    private static final double METRES_PER_FOOT = 0.3048;
    private static final double FEET_PER_STATUTE_MILE = 5280.0;

    /**
     * Compact constructor with validation.
     */
    public RunwayVisualRange {
        validateRunway(runway);
        validateVisualRange(visualRange, variableLow, variableHigh);
        validatePrefix(prefix);
        validateTrend(trend);
        validateUnit(unit);
    }

    /**
     * RVR in feet, the United States form.
     *
     * @param runway       runway identifier
     * @param visualRange  visual range in feet (null if variable)
     * @param variableLow  lower bound in feet (null if not variable)
     * @param variableHigh upper bound in feet (null if not variable)
     * @param prefix       "P", "M" or null
     * @param trend        "D", "N", "U" or null
     */
    public RunwayVisualRange(String runway, Integer visualRange, Integer variableLow,
                             Integer variableHigh, String prefix, String trend) {
        this(runway, visualRange, variableLow, variableHigh, prefix, trend, FEET);
    }

    /**
     * Factory method for a simple RVR in feet.
     *
     * @param runway          runway identifier
     * @param visualRangeFeet visual range in feet
     * @return new RunwayVisualRange instance
     */
    public static RunwayVisualRange of(String runway, int visualRangeFeet) {
        return new RunwayVisualRange(runway, visualRangeFeet, null, null, null, null);
    }

    /**
     * Factory method for a variable RVR in feet.
     *
     * @param runway  runway identifier
     * @param varLow  lower bound in feet
     * @param varHigh upper bound in feet
     * @return new RunwayVisualRange instance
     */
    public static RunwayVisualRange variable(String runway, int varLow, int varHigh) {
        return new RunwayVisualRange(runway, null, varLow, varHigh, null, null);
    }

    /**
     * Validate runway identifier format.
     */
    private static void validateRunway(String runway) {
        if (runway == null || runway.isBlank()) {
            throw new IllegalArgumentException("Runway identifier cannot be null or blank");
        }

        // Runway format: 01-36 optionally followed by L/C/R
        String trimmed = runway.trim().toUpperCase();
        if (!ValidationPatterns.RUNWAY_IDENTIFIER.matcher(trimmed).matches()) {
            throw new InvalidObservationException(
                    "RunwayVisualRange.runway",
                    runway,
                    "Invalid runway identifier format (expected format: 01-36 optionally followed by L, C, or R)"
            );
        }
    }

    /**
     * Validate visual range values.
     */
    private static void validateVisualRange(Integer visualRange, Integer varLow, Integer varHigh) {
        if (visualRange == null && (varLow == null || varHigh == null)) {
            throw new IllegalArgumentException(
                    "Must have either visualRange or both variableLow and variableHigh"
            );
        }

        if (visualRange != null && visualRange < 0) {
            throw new InvalidObservationException(
                    "RunwayVisualRange.visualRange", String.valueOf(visualRange), "Visual range cannot be negative");
        }

        if (varLow != null || varHigh != null) {
            validateVariableRange(varLow, varHigh);
        }
    }

    /**
     * Validate variable range bounds.
     */
    private static void validateVariableRange(Integer varLow, Integer varHigh) {
        if (varLow == null || varHigh == null) {
            throw new IllegalArgumentException(
                    "Both variableLow and variableHigh must be provided together"
            );
        }

        if (varLow < 0) {
            throw new InvalidObservationException(
                    "RunwayVisualRange.variableLow", String.valueOf(varLow), "Variable low cannot be negative");
        }

        if (varHigh < 0) {
            throw new InvalidObservationException(
                    "RunwayVisualRange.variableHigh", String.valueOf(varHigh), "Variable high cannot be negative");
        }

        if (varLow > varHigh) {
            throw new InvalidObservationException(
                    "RunwayVisualRange.variableLow",
                    String.valueOf(varLow),
                    "Variable low cannot be greater than variable high (" + varHigh + ")"
            );
        }
    }

    /**
     * Validate prefix modifier.
     */
    private static void validatePrefix(String prefix) {
        if (prefix != null && !prefix.isBlank()) {
            String upper = prefix.trim().toUpperCase();
            if (!upper.equals("P") && !upper.equals("M")) {
                throw new InvalidObservationException(
                        "RunwayVisualRange.prefix", prefix, "Invalid prefix (valid values: P, M)"
                );
            }
        }
    }

    /**
     * Validate trend indicator.
     */
    private static void validateTrend(String trend) {
        if (trend != null && !trend.isBlank()) {
            String upper = trend.trim().toUpperCase();
            if (!upper.equals("D") && !upper.equals("N") && !upper.equals("U")) {
                throw new InvalidObservationException(
                        "RunwayVisualRange.trend", trend, "Invalid trend (valid values: D, N, U)"
                );
            }
        }
    }

    /**
     * Validate the reported unit.
     */
    private static void validateUnit(String unit) {
        if (!FEET.equals(unit) && !METRES.equals(unit)) {
            throw new InvalidObservationException(
                    "RunwayVisualRange.unit", String.valueOf(unit), "Invalid unit (valid values: FT, M)");
        }
    }

    /**
     * Check if this RVR has variable range values.
     *
     * @return true if the range is variable (e.g., 1800V2400), false if fixed
     */
    public boolean isVariable() {
        return variableLow != null && variableHigh != null;
    }

    /**
     * Check if visibility is reported as greater than the measured value.
     *
     * @return true if prefix is "P" (greater than)
     */
    public boolean isGreaterThan() {
        return "P".equalsIgnoreCase(prefix);
    }

    /**
     * Check if visibility is reported as less than the measured value.
     *
     * @return true if prefix is "M" (less than)
     */
    public boolean isLessThan() {
        return "M".equalsIgnoreCase(prefix);
    }

    /**
     * Get the trend description in human-readable format.
     *
     * @return "Decreasing", "No Change", "Increasing", or "Unknown"
     */
    public String getTrendDescription() {
        if (trend == null || trend.isBlank()) {
            return "Unknown";
        }

        return switch (trend.trim().toUpperCase()) {
            case "D" -> "Decreasing";
            case "N" -> "No Change";
            case "U" -> "Increasing";
            default -> "Unknown";
        };
    }

    /**
     * Get the visual range in feet, converted from the reported unit.
     * Kept under the Bronze key "visualRangeFeet", read by the Silver layer.
     *
     * @return visual range in feet, or null if variable
     */
    public Integer getVisualRangeFeet() {
        return toFeet(visualRange);
    }

    /**
     * @return lower bound of a variable range in feet, or null if not variable
     */
    public Integer getVariableLowFeet() {
        return toFeet(variableLow);
    }

    /**
     * @return upper bound of a variable range in feet, or null if not variable
     */
    public Integer getVariableHighFeet() {
        return toFeet(variableHigh);
    }

    /**
     * Get visual range in statute miles. If range is variable, returns the midpoint.
     *
     * @return visual range in statute miles
     */
    public double getVisualRangeStatuteMiles() {
        double value = reportedValueOrMidpoint();
        double feet = FEET.equals(unit) ? value : value / METRES_PER_FOOT;
        return feet / FEET_PER_STATUTE_MILE;
    }

    /**
     * Get visual range in meters. If range is variable, returns the midpoint.
     *
     * @return visual range in meters
     */
    public double getVisualRangeMeters() {
        double value = reportedValueOrMidpoint();
        return FEET.equals(unit) ? value * METRES_PER_FOOT : value;
    }

    private double reportedValueOrMidpoint() {
        if (isVariable()) {
            return (variableLow + variableHigh) / 2.0;
        }
        return visualRange != null ? visualRange : 0.0;
    }

    private Integer toFeet(Integer value) {
        if (value == null) {
            return null;
        }
        return FEET.equals(unit) ? value : (int) Math.round(value / METRES_PER_FOOT);
    }

    /**
     * Get a human-readable summary of the RVR, in the reported unit.
     *
     * @return formatted string describing the RVR
     */
    public String getSummary() {
        String unitLabel = FEET.equals(unit) ? " feet" : " metres";
        StringBuilder sb = new StringBuilder();
        sb.append("Runway ").append(runway).append(": ");

        if (isGreaterThan()) {
            sb.append("Greater than ");
        } else if (isLessThan()) {
            sb.append("Less than ");
        }

        if (isVariable()) {
            sb.append(variableLow).append(" to ").append(variableHigh).append(unitLabel);
        } else {
            sb.append(visualRange).append(unitLabel);
        }

        if (trend != null && !trend.isBlank()) {
            sb.append(", ").append(getTrendDescription());
        }

        return sb.toString();
    }

    @SuppressWarnings("NullableProblems")
    @Override
    public String toString() {
        String suffix = FEET.equals(unit) ? "ft" : "m";
        StringBuilder sb = new StringBuilder("RunwayVisualRange{runway='").append(runway).append("'");

        if (visualRange != null) {
            sb.append(", visualRange=");
            if (prefix != null && !prefix.isBlank()) sb.append(prefix);
            sb.append(visualRange).append(suffix);
        } else if (isVariable()) {
            sb.append(", variable=");
            if (prefix != null && !prefix.isBlank()) sb.append(prefix);
            sb.append(variableLow).append("-").append(variableHigh).append(suffix);
        }

        if (trend != null && !trend.isBlank()) {
            sb.append(", trend=").append(trend);
        }

        sb.append("}");
        return sb.toString();
    }
}
