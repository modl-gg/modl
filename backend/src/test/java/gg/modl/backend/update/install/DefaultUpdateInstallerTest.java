package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.update.ReleaseVersion;
import org.junit.jupiter.api.Test;

class DefaultUpdateInstallerTest {
    @Test
    void theAuditDescriptionNamesTheVersionsButNotTheRequester() {
        String description = DefaultUpdateInstaller.startedDescription(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.1"));

        assertThat(description).isEqualTo("Update from modl 3.0.0 to 3.0.1 started");
        assertThat(description).doesNotContain("@").doesNotContain("by");
    }
}
