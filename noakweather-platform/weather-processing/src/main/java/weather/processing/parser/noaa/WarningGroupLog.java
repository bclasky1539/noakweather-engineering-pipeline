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
package weather.processing.parser.noaa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Audit log for report groups the NOAA parsers accept with a questionable value
 * (#221). The value is stored and a WARNING parse issue is recorded; every such
 * group is logged at DEBUG on one category, so enabling DEBUG for
 * {@link #CATEGORY} alone shows each one with its component and value. The
 * sibling of {@link RejectedGroupLog}.
 */
final class WarningGroupLog {

    /**
     * Log category for report groups accepted with a questionable value.
     */
    static final String CATEGORY = "weather.processing.parser.noaa.Warning";

    private static final Logger LOGGER = LoggerFactory.getLogger(CATEGORY);

    private WarningGroupLog() {
    }

    /**
     * Log a group accepted with a questionable value, at DEBUG.
     *
     * @param groupType human-readable group name, e.g. "tempDewpoint"
     * @param text      the group as reported
     * @param component the questionable field as {@code ClassName.field}
     * @param reason    why the value is questionable
     */
    static void log(String groupType, String text, String component, String reason) {
        LOGGER.debug("Warning {} '{}' [{}]: {}", groupType, text, component, reason);
    }
}
