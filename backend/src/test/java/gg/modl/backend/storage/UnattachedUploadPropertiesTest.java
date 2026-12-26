package gg.modl.backend.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class UnattachedUploadPropertiesTest {
    @Test
    void aLifetimeFromOneHourToThirtyDaysIsAccepted() {
        for (Duration lifetime : List.of(Duration.ofHours(1), Duration.ofHours(24), Duration.ofDays(30))) {
            assertThat(new UnattachedUploadProperties(lifetime).unattachedUploadTtl()).isEqualTo(lifetime);
        }
    }

    @Test
    void anotherLifetimeIsRefusedNamingTheVariable() {
        for (Duration lifetime : List.of(Duration.ofHours(-1), Duration.ZERO, Duration.ofMinutes(59), Duration.ofDays(30).plusSeconds(1))) {
            assertThatThrownBy(() -> new UnattachedUploadProperties(lifetime)).as("%s", lifetime)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("MODL_STORAGE_UNATTACHED_UPLOAD_TTL must be between");
        }
    }
}
