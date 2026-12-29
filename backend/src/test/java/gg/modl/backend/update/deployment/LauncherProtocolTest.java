package gg.modl.backend.update.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.update.deployment.LauncherProtocol.Capability;
import gg.modl.backend.update.deployment.LauncherProtocol.Descriptor;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LauncherProtocolTest {
    private static final String FIXTURE = "golden/launcher-protocol.txt";
    private static final String KEY = "0123456789abcdef";

    @Test
    void theProtocolMatchesTheCommittedFixture() throws IOException {
        assertThat(LauncherProtocol.fixtureLines())
            .as("A changed launcher protocol breaks launchers already installed; update %s only with a deliberate protocol change",
                FIXTURE)
            .containsExactlyElementsOf(fixture());
    }

    @Test
    void aDescriptorSurvivesFormatAndParse() {
        Descriptor written = Descriptor.ofThisLauncher(ReleaseVersion.parse("3.0.1"), Set.of(KEY), Path.of("/srv/modl data"));

        Descriptor read = LauncherProtocol.parse(written.format());

        assertThat(read).isEqualTo(written);
        assertThat(read.can(Capability.RESTART)).isTrue();
        assertThat(read.can(Capability.UPDATE)).isTrue();
        assertThat(read.dataDirectory()).isEqualTo(Path.of("/srv/modl data"));
    }

    @Test
    void unknownKeysAndCapabilitiesAreIgnored() {
        Descriptor read = LauncherProtocol.parse("version=3.2.0;future=yes;capabilities=restart,teleport;junk;keys=" + KEY);

        assertThat(read.version()).isEqualTo(ReleaseVersion.parse("3.2.0"));
        assertThat(read.capabilities()).containsExactly(Capability.RESTART);
        assertThat(read.keyIds()).containsExactly(KEY);
        assertThat(read.dataDirectory()).isNull();
    }

    @Test
    void aDescriptorWithoutAVersionIsRefused() {
        assertThatThrownBy(() -> LauncherProtocol.parse("keys=" + KEY)).isInstanceOf(LauncherProtocolException.class)
            .hasMessageContaining("MODL_LAUNCHER");
        assertThatThrownBy(() -> LauncherProtocol.parse("version=banana")).isInstanceOf(LauncherProtocolException.class);
        assertThatThrownBy(() -> LauncherProtocol.parse("version=3.0.0;keys=nothex")).isInstanceOf(LauncherProtocolException.class);
        assertThatThrownBy(() -> LauncherProtocol.parse("version=3.0.0;dataDir=relative")).isInstanceOf(LauncherProtocolException.class);
    }

    @Test
    void theChildAppliesTheSupervisorsDataDirectoryAboveTheDotenvFile() {
        Descriptor launcher = Descriptor.ofThisLauncher(ReleaseVersion.parse("3.0.0"), Set.of(), Path.of("/data"));

        Map<String, Object> properties = launcher.childProperties(Map.of("MODL_DATA_DIR", "/elsewhere", "modl.data-dir", "/other"));

        assertThat(properties).containsEntry("modl.data-dir", Path.of("/data").toString()).containsEntry("MODL_DATA_DIR", "/elsewhere");
    }

    private static List<String> fixture() throws IOException {
        try (InputStream stream = LauncherProtocolTest.class.getClassLoader().getResourceAsStream(FIXTURE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing " + FIXTURE);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }
}
