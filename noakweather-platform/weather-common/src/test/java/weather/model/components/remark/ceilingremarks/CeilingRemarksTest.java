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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CeilingRemarksTest {

    @Test
    @DisplayName("empty() should have all fields null")
    void testEmpty() {
        CeilingRemarks remarks = CeilingRemarks.empty();

        assertThat(remarks.variableCeiling()).isNull();
        assertThat(remarks.ceilingSecondSite()).isNull();
        assertThat(remarks.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("Should be non-empty when only variableCeiling is present")
    void testIsEmpty_OnlyVariableCeiling() {
        VariableCeiling ceiling = VariableCeiling.fromHundreds(5, 10);
        CeilingRemarks remarks = new CeilingRemarks(ceiling, null, null, null);

        assertThat(remarks.isEmpty()).isFalse();
        assertThat(remarks.variableCeiling()).isEqualTo(ceiling);
    }

    @Test
    @DisplayName("withVariableCeiling should replace variable ceiling and preserve second site")
    void testWithVariableCeiling() {
        CeilingSecondSite secondSite = CeilingSecondSite.fromHundreds(2, "RY11");
        VariableCeiling variable = VariableCeiling.fromHundreds(5, 10);
        CeilingRemarks original = new CeilingRemarks(null, secondSite, null, null);

        CeilingRemarks updated = original.withVariableCeiling(variable);

        assertThat(updated.variableCeiling()).isEqualTo(variable);
        assertThat(updated.ceilingSecondSite()).isEqualTo(secondSite);
    }

    @Test
    @DisplayName("withCeilingSecondSite should replace second site and preserve variable ceiling")
    void testWithCeilingSecondSite() {
        VariableCeiling variable = VariableCeiling.fromHundreds(5, 10);
        CeilingSecondSite secondSite = CeilingSecondSite.fromHundreds(2, "RY11");
        CeilingRemarks original = new CeilingRemarks(variable, null, null, null);

        CeilingRemarks updated = original.withCeilingSecondSite(secondSite);

        assertThat(updated.ceilingSecondSite()).isEqualTo(secondSite);
        assertThat(updated.variableCeiling()).isEqualTo(variable);
    }

    @Test
    void testWithCloudBase_SetsValueAndKeepsOthers() {
        VariableCeiling variable = VariableCeiling.fromHundreds(5, 10);
        CeilingRemarks original = new CeilingRemarks(variable, null, null, null);
        CloudBaseHeight cloudBase = CloudBaseHeight.ofMetres(150);

        CeilingRemarks updated = original.withCloudBase(cloudBase);

        assertThat(updated.cloudBase()).isEqualTo(cloudBase);
        assertThat(updated.variableCeiling()).isEqualTo(variable);
    }

    @Test
    void testWithCeilometer() {
        CeilometerCloud reading = CeilometerCloud.noCloudDetected("30");

        CeilingRemarks updated = CeilingRemarks.empty().withCeilometer(reading);

        assertThat(updated.ceilometer()).isEqualTo(reading);
        assertThat(updated.isEmpty()).isFalse();
        assertThat(updated.variableCeiling()).isNull();
        assertThat(updated.ceilingSecondSite()).isNull();
        assertThat(updated.cloudBase()).isNull();
    }

    @Test
    void testIsEmpty_FalseWhenOnlyCloudBaseSet() {
        assertThat(CeilingRemarks.empty().withCloudBase(CloudBaseHeight.ofMetres(80)).isEmpty()).isFalse();
    }

    @Test
    void testWithVariableCeiling_KeepsCloudBase() {
        CloudBaseHeight cloudBase = CloudBaseHeight.ofMetres(120);
        CeilingRemarks original = CeilingRemarks.empty().withCloudBase(cloudBase);

        CeilingRemarks updated = original.withVariableCeiling(VariableCeiling.fromHundreds(5, 10));

        assertThat(updated.cloudBase()).isEqualTo(cloudBase);
    }
}
