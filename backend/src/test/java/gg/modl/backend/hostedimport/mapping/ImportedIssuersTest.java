package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ImportedIssuersTest {
    @Test
    void aNameIsTheIdOfTheOneRestoredStaffMemberWhoHadIt() {
        ImportedIssuers issuers = new ImportedIssuers(Map.of("a", "new-a", "b", "new-b", "c", "new-c"),
            Map.of("a", "Amy", "b", "Sam", "c", "sam", "d", "Gone"));

        assertThat(issuers.staffIdNamed("aMY")).isEqualTo("new-a");
        assertThat(issuers.staffIdNamed("Sam")).isNull();
        assertThat(issuers.staffIdNamed("Gone")).isNull();
        assertThat(issuers.staffIdNamed(null)).isNull();
    }
}
