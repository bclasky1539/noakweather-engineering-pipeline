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

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A ceilometer cloud reading from the remarks, e.g.
 * "CLD FROM CEILOMETER RWY 30 SCT 3400FT" or "CLD FROM CEILOMETER RWY 30 NCD" (#59).
 * <p>
 * The reading belongs to the ceilometer at one runway. It is supplementary to the
 * main-body sky condition group and does not replace it. No layers mean the
 * ceilometer reported NCD (no cloud detected).
 *
 * @param runway the runway designator of the ceilometer, e.g. "30" or "12L"
 * @param layers the reported layers in order; empty for NCD
 */
public record CeilometerCloud(String runway, List<CeilometerLayer> layers) {

    private static final Pattern RUNWAY_PATTERN = Pattern.compile("\\d{2}[LCR]?");

    public CeilometerCloud {
        if (runway == null || !RUNWAY_PATTERN.matcher(runway).matches()) {
            throw new InvalidObservationException("CeilometerCloud.runway", runway,
                    "Ceilometer runway must be two digits with an optional L, C or R");
        }
        layers = layers == null ? List.of() : List.copyOf(layers);
    }

    /**
     * Creates a reading for a ceilometer that reported NCD (no cloud detected).
     *
     * @param runway the runway designator
     * @return a reading with no layers
     */
    public static CeilometerCloud noCloudDetected(String runway) {
        return new CeilometerCloud(runway, List.of());
    }

    /**
     * @return true if the ceilometer reported NCD (no cloud detected)
     */
    public boolean isNoCloudDetected() {
        return layers.isEmpty();
    }

    /**
     * @return the remark as written, e.g. "CLD FROM CEILOMETER RWY 30 SCT 3400FT"
     */
    public String toMetarCode() {
        String reading = isNoCloudDetected()
                ? "NCD"
                : layers.stream().map(CeilometerLayer::toMetarCode).collect(Collectors.joining(" "));
        return "CLD FROM CEILOMETER RWY " + runway + " " + reading;
    }

    /**
     * @return a readable summary, e.g. "Ceilometer RWY 30: Scattered at 3400 ft"
     */
    public String getSummary() {
        String reading = isNoCloudDetected()
                ? "no cloud detected"
                : layers.stream().map(CeilometerLayer::getSummary).collect(Collectors.joining(", "));
        return "Ceilometer RWY " + runway + ": " + reading;
    }
}
