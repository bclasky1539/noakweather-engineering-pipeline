package weather.model.components;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import weather.exception.InvalidObservationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SeaStateTest {

    @ParameterizedTest
    @CsvSource({
            "13, , 9,   13, , 9,   W13/H9",
            "12, , 40,  12, , 40,  W12/H40",
            "M01, 3, ,  -1, 3, ,   WM01/S3",
            "05, 0, ,   5, 0, ,    W05/S0",
            "//, , //,  , , ,      W///H//",
            "//, /, ,   , , ,      W///H//"
    })
    void testFromMetarGroup(String temp, String state, String height,
                            Integer expectedTemp, Integer expectedState, Integer expectedHeight, String expectedCode) {
        SeaState seaState = SeaState.fromMetarGroup(temp, state, height);

        assertThat(seaState.seaSurfaceTemperatureCelsius()).isEqualTo(expectedTemp);
        assertThat(seaState.stateOfSea()).isEqualTo(expectedState);
        assertThat(seaState.significantWaveHeightDecimetres()).isEqualTo(expectedHeight);
        assertThat(seaState.toMetarCode()).isEqualTo(expectedCode);
    }

    @Test
    void testWaveHeightMetresAndSummary() {
        SeaState seaState = SeaState.fromMetarGroup("13", null, "9");

        assertThat(seaState.getSignificantWaveHeightMetres()).isEqualTo(0.9);
        assertThat(seaState.getSummary()).isEqualTo("Sea 13°C, significant wave height 0.9 m");
    }

    @Test
    void testSummary_StateOfSea() {
        assertThat(SeaState.fromMetarGroup("12", "3", null).getSummary()).isEqualTo("Sea 12°C, state of sea 3");
    }

    @Test
    void testSummary_NotReported() {
        SeaState seaState = SeaState.fromMetarGroup("//", null, "//");

        assertThat(seaState.getSignificantWaveHeightMetres()).isNull();
        assertThat(seaState.getSummary()).isEqualTo("Sea temperature not reported, sea state not reported");
    }

    @ParameterizedTest
    @CsvSource({
            "-11, ,   , SeaState.seaSurfaceTemperatureCelsius",
            "41,  ,   , SeaState.seaSurfaceTemperatureCelsius",
            "10,  -1, , SeaState.stateOfSea",
            "10,  10, , SeaState.stateOfSea",
            "10,  , -1, SeaState.significantWaveHeightDecimetres",
            "10,  , 1000, SeaState.significantWaveHeightDecimetres",
            "10,  3, 9, SeaState.stateOfSea"
    })
    void testOutOfRange_Rejected(Integer temp, Integer state, Integer height, String component) {
        assertThatThrownBy(() -> new SeaState(temp, state, height))
                .isInstanceOf(InvalidObservationException.class)
                .hasFieldOrPropertyWithValue("component", component);
    }

    @ParameterizedTest
    @CsvSource({"-10, , 0", "40, 9, ", ", 0, ", ", , 999"})
    void testBoundaries_Accepted(Integer temp, Integer state, Integer height) {
        assertThat(new SeaState(temp, state, height)).isNotNull();
    }
}
