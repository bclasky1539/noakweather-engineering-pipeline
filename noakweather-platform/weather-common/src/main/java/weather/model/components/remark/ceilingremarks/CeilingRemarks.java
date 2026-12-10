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

/**
 * Groups ceiling-related remarks: variable ceiling and ceiling height at
 * a second observation site.
 * <p>
 * Each field is independently optional.
 *
 * @param variableCeiling   variable ceiling observation, or null if not reported
 * @param ceilingSecondSite ceiling height at a second observation site, or null if not reported
 * @param cloudBase         lowest cloud base height in metres (QBBhhh), or null if not reported
 */
public record CeilingRemarks(VariableCeiling variableCeiling, CeilingSecondSite ceilingSecondSite,
                             CloudBaseHeight cloudBase) {

    /**
     * @return an empty CeilingRemarks with all fields null
     */
    public static CeilingRemarks empty() {
        return new CeilingRemarks(null, null, null);
    }

    /**
     * @return true if none of the ceiling remark fields are present
     */
    public boolean isEmpty() {
        return variableCeiling == null && ceilingSecondSite == null && cloudBase == null;
    }

    /**
     * Returns a copy of this record with the variable ceiling replaced.
     *
     * @param c the new variable ceiling, or null to clear it
     * @return a new CeilingRemarks with the given variable ceiling and other fields unchanged
     */
    public CeilingRemarks withVariableCeiling(VariableCeiling c) {
        return new CeilingRemarks(c, ceilingSecondSite, cloudBase);
    }

    /**
     * Returns a copy of this record with the second-site ceiling replaced.
     *
     * @param c the new second-site ceiling, or null to clear it
     * @return a new CeilingRemarks with the given second-site ceiling and other fields unchanged
     */
    public CeilingRemarks withCeilingSecondSite(CeilingSecondSite c) {
        return new CeilingRemarks(variableCeiling, c, cloudBase);
    }

    /**
     * Returns a copy of this record with the cloud base replaced.
     *
     * @param c the new cloud base, or null to clear it
     * @return a new CeilingRemarks with the given cloud base and other fields unchanged
     */
    public CeilingRemarks withCloudBase(CloudBaseHeight c) {
        return new CeilingRemarks(variableCeiling, ceilingSecondSite, c);
    }
}
