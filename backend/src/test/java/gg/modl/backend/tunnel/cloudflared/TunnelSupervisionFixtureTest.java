package gg.modl.backend.tunnel.cloudflared;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class TunnelSupervisionFixtureTest {
    private static final String FIXTURE = "tunnel-supervision.txt";

    @Test
    void theCommittedFixtureNamesTheTunnelFilesAndTheLongestRetry() throws IOException {
        assertThat(fixture()).containsExactly(
            "config-file " + TunnelDirectory.CONFIG_FILE,
            "longest-retry-seconds " + CloudflaredSupervisor.Timing.standard().maxRetry().toSeconds(),
            "pid-file " + TunnelDirectory.PID_FILE);
    }

    private static List<String> fixture() throws IOException {
        try (InputStream file = Objects.requireNonNull(TunnelSupervisionFixtureTest.class.getResourceAsStream(FIXTURE), FIXTURE)) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }
}
