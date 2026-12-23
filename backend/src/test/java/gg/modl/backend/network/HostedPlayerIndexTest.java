package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.proto.modl.v1.HostedPlayersEvent;
import java.util.List;
import org.junit.jupiter.api.Test;

class HostedPlayerIndexTest {
    private static final String CORE = "core-connection";
    private static final String FIRST = "00000000-0000-0000-0000-000000000001";
    private static final String SECOND = "00000000-0000-0000-0000-000000000002";

    private final HostedPlayerIndex index = new HostedPlayerIndex();

    @Test
    void aSnapshotThatIsStillStreamingKeepsThePlayersOfTheLastCompleteOne() {
        index.apply(CORE, HostedPlayersEvent.newBuilder().setReplace(true).addJoinedUuids(FIRST).addJoinedUuids(SECOND)
            .setSnapshotComplete(true).build());

        index.apply(CORE, HostedPlayersEvent.newBuilder().setReplace(true).addJoinedUuids(FIRST).build());

        assertThat(index.coreHosting(SECOND, List.of(CORE))).contains(CORE);

        index.apply(CORE, HostedPlayersEvent.newBuilder().setSnapshotComplete(true).build());

        assertThat(index.coreHosting(FIRST, List.of(CORE))).contains(CORE);
        assertThat(index.coreHosting(SECOND, List.of(CORE))).isEmpty();
    }

    @Test
    void aPlayerWhoLeavesDuringASnapshotIsNoLongerHosted() {
        index.apply(CORE, HostedPlayersEvent.newBuilder().setReplace(true).addJoinedUuids(FIRST).setSnapshotComplete(true).build());
        index.apply(CORE, HostedPlayersEvent.newBuilder().setReplace(true).build());

        index.apply(CORE, HostedPlayersEvent.newBuilder().addLeftUuids(FIRST).build());

        assertThat(index.coreHosting(FIRST, List.of(CORE))).isEmpty();
    }

    @Test
    void aCoreThatNeverCompletesASnapshotIsReplacedOnEveryReplace() {
        index.apply(CORE, HostedPlayersEvent.newBuilder().setReplace(true).addJoinedUuids(FIRST).build());
        index.apply(CORE, HostedPlayersEvent.newBuilder().setReplace(true).addJoinedUuids(SECOND).build());

        assertThat(index.coreHosting(FIRST, List.of(CORE))).isEmpty();
        assertThat(index.coreHosting(SECOND, List.of(CORE))).contains(CORE);
    }
}
