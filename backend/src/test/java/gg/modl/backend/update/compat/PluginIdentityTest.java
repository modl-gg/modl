package gg.modl.backend.update.compat;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.update.version.CompatibilityHeaders;
import org.junit.jupiter.api.Test;

class PluginIdentityTest {
    private static final String UNKNOWN_PLATFORM = "UNKNOWN";

    @Test
    void aPlatformOfTheSharedMaximumLengthIsKept() {
        String platform = "P".repeat(CompatibilityHeaders.MAX_PLATFORM_LENGTH);

        assertThat(PluginIdentity.of("3.0.0", null, platform).platform()).isEqualTo(platform);
    }

    @Test
    void aPlatformLongerThanTheSharedMaximumBecomesUnknown() {
        String platform = "P".repeat(CompatibilityHeaders.MAX_PLATFORM_LENGTH + 1);

        assertThat(PluginIdentity.of("3.0.0", null, platform).platform()).isEqualTo(UNKNOWN_PLATFORM);
    }

    @Test
    void aBootIdOfTheSharedMaximumLengthIsKept() {
        String bootId = "a".repeat(CompatibilityHeaders.MAX_BOOT_ID_LENGTH);

        assertThat(PluginIdentity.of("3.0.0", bootId, "PAPER").bootId()).isEqualTo(bootId);
    }

    @Test
    void aBootIdLongerThanTheSharedMaximumIsDropped() {
        String bootId = "a".repeat(CompatibilityHeaders.MAX_BOOT_ID_LENGTH + 1);

        assertThat(PluginIdentity.of("3.0.0", bootId, "PAPER").bootId()).isNull();
    }
}
