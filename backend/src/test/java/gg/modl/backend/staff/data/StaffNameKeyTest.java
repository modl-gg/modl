package gg.modl.backend.staff.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StaffNameKeyTest {
    @Test
    void onlyAsciiCapitalsAreFolded() {
        assertThat(StaffNameKey.of("Alice_Mod2")).isEqualTo("alice_mod2");
        assertThat(StaffNameKey.of("ÉMILE")).isEqualTo("Émile");
        assertThat(StaffNameKey.of("İVAN Жуков")).isEqualTo("İvan Жуков");
    }

    @Test
    void theKeyKeepsTheLengthOfTheName() {
        String name = "İİİ ÀÉÎ Zz";
        assertThat(StaffNameKey.of(name)).hasSize(name.length());
    }
}
