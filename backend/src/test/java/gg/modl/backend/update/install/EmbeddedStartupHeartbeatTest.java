package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.selection.StartupHeartbeat;
import gg.modl.update.EmbeddedUpdateContract;
import gg.modl.update.HostDescriptor;
import gg.modl.update.ReleaseVersion;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class EmbeddedStartupHeartbeatTest {
    @Test
    void aHeartbeatIsReportedToTheEmbeddedHostAsTheStartupPhase() {
        List<String> reported = new CopyOnWriteArrayList<>();
        EmbeddedUpdateInputs inputs = new EmbeddedUpdateInputs(version -> CompletableFuture.completedFuture(null), () -> { },
            reported::add, new HostDescriptor(EmbeddedUpdateContract.HOST_API, ReleaseVersion.parse("3.0.0"), List.of()));

        EmbeddedStartupHeartbeat.of(inputs).beat();

        assertThat(reported).containsExactly(EmbeddedUpdateContract.PHASE_STARTUP_HEARTBEAT);
    }

    @Test
    void withoutAnEmbeddedHostTheHeartbeatDoesNothing() {
        assertThat(EmbeddedStartupHeartbeat.of(null)).isSameAs(StartupHeartbeat.NONE);
    }
}
