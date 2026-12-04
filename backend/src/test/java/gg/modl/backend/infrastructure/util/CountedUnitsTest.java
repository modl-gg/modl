package gg.modl.backend.infrastructure.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CountedUnitsTest {

    @Test
    void oneIsSingular() {
        assertThat(CountedUnits.days(1)).isEqualTo("1 day");
        assertThat(CountedUnits.describe(1, "hour")).isEqualTo("1 hour");
    }

    @Test
    void everyOtherAmountIsPlural() {
        assertThat(CountedUnits.days(0)).isEqualTo("0 days");
        assertThat(CountedUnits.days(2)).isEqualTo("2 days");
        assertThat(CountedUnits.days(365)).isEqualTo("365 days");
        assertThat(CountedUnits.describe(-1, "minute")).isEqualTo("-1 minutes");
    }
}
