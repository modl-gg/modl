package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostedPlayersReporterTest {
    private final Map<UUID, String> online = new LinkedHashMap<>();
    private final List<HostedPlayersEvent> sent = new ArrayList<>();
    private final AtomicLong now = new AtomicLong(1_000);
    private final HostedPlayersReporter reporter = new HostedPlayersReporter(() -> new HashMap<>(online),
            envelope -> sent.add(envelope.getHostedPlayers()), new RecordingPluginLogger(), now::get);

    @Test
    void nothingIsSentBeforeTheLinkIsUp() {
        online.put(UUID.randomUUID(), "lobby");

        reporter.flush();

        assertTrue(sent.isEmpty());
    }

    @Test
    void aConnectSendsTheWholeListStartingWithAReplaceAtTheFlushPace() {
        for (int index = 0; index < HostedPlayersReporter.CHUNK_SIZE + 5; index++) online.put(UUID.randomUUID(), "lobby");

        reporter.connected();
        assertEquals(HostedPlayersReporter.EVENTS_PER_FLUSH, sent.size());
        drainAll();

        assertTrue(sent.get(0).getReplace());
        assertFalse(sent.get(1).getReplace());
        assertEquals(HostedPlayersReporter.CHUNK_SIZE, sent.get(0).getJoinedUuidsCount());
        assertEquals(5, sent.get(1).getJoinedUuidsCount());
        assertEquals(HostedPlayersReporter.CHUNK_SIZE + 5, sent.get(1).getOnlineCount());
        assertEquals(HostedPlayersReporter.CHUNK_SIZE + 5, placements().size());
        assertTrue(sent.stream().allMatch(event -> event.getPlacementsCount() <= HostedPlayersReporter.PLACEMENT_CHUNK_SIZE));
        assertTrue(sent.get(sent.size() - 1).getSnapshotComplete());
        assertEquals(1, sent.stream().filter(HostedPlayersEvent::getSnapshotComplete).count());
    }

    @Test
    void anEmptyServerStillReplacesTheList() {
        reporter.connected();

        assertEquals(1, sent.size());
        assertTrue(sent.get(0).getReplace());
        assertTrue(sent.get(0).getSnapshotComplete());
        assertEquals(0, sent.get(0).getOnlineCount());
    }

    @Test
    void flushesSendOnlyChangesAndNothingWhenNothingChanged() {
        UUID stays = UUID.randomUUID();
        UUID leaves = UUID.randomUUID();
        online.put(stays, "lobby");
        online.put(leaves, "lobby");
        reporter.connected();
        drainAll();
        sent.clear();

        reporter.flush();
        assertTrue(sent.isEmpty());

        UUID joins = UUID.randomUUID();
        online.remove(leaves);
        online.put(joins, "survival");
        reporter.flush();

        assertEquals(joins.toString(), sent.get(0).getJoinedUuids(0));
        assertEquals(leaves.toString(), sent.get(0).getLeftUuids(0));
        assertTrue(sent.get(0).getSequence() > 0);
        assertEquals(placement(joins, "survival"), sent.get(1).getPlacements(0));
    }

    @Test
    void aPlayerSwitchingServersIsReportedAsANewPlacementOnly() {
        UUID player = UUID.randomUUID();
        online.put(player, "lobby");
        reporter.connected();
        sent.clear();

        online.put(player, "survival");
        reporter.flush();

        assertEquals(1, sent.size());
        assertEquals(0, sent.get(0).getJoinedUuidsCount());
        assertEquals(placement(player, "survival"), sent.get(0).getPlacements(0));
    }

    @Test
    void aServerNameTheHubWouldRefuseIsNotPlaced() {
        online.put(UUID.randomUUID(), "");
        online.put(UUID.randomUUID(), "bad name");

        reporter.connected();

        assertEquals(2, sent.get(0).getJoinedUuidsCount());
        assertTrue(placements().isEmpty());
    }

    @Test
    void aMoveToAServerTheHubWouldRefuseEndsTheOldPlacement() {
        UUID player = UUID.randomUUID();
        online.put(player, "lobby");
        reporter.connected();
        sent.clear();

        online.put(player, "bad name");
        reporter.flush();
        reporter.flush();

        assertEquals(1, sent.size());
        assertEquals(player.toString(), sent.get(0).getLeftUuids(0));
        assertEquals(player.toString(), sent.get(0).getJoinedUuids(0));
        assertFalse(sent.get(0).getReplace());
        assertTrue(placements().isEmpty());

        online.put(player, "survival");
        reporter.flush();
        assertEquals(placement(player, "survival"), sent.get(1).getPlacements(0));
    }

    @Test
    void aLostReportIsAnsweredWithAFreshSnapshot() {
        UUID player = UUID.randomUUID();
        online.put(player, "lobby");
        reporter.connected();
        drainAll();
        sent.clear();

        reporter.resend();
        drainAll();

        assertTrue(sent.get(0).getReplace());
        assertEquals(placement(player, "lobby"), sent.get(sent.size() - 1).getPlacements(0));
        assertEquals(1, sent.stream().filter(HostedPlayersEvent::getSnapshotComplete).count());
    }

    @Test
    void aCompleteSnapshotIsSentAgainAfterTheSnapshotInterval() {
        UUID player = UUID.randomUUID();
        online.put(player, "lobby");
        reporter.connected();
        sent.clear();

        now.addAndGet(HostedPlayersReporter.SNAPSHOT_MILLIS);
        reporter.flush();

        assertTrue(sent.get(0).getReplace());
        assertEquals(placement(player, "lobby"), sent.get(sent.size() - 1).getPlacements(0));
        assertTrue(sent.get(sent.size() - 1).getSnapshotComplete());
    }

    @Test
    void aRefusedSendTakesAFreshSnapshotOnTheNextFlush() {
        online.put(UUID.randomUUID(), "lobby");
        List<HostedPlayersEvent> accepted = new ArrayList<>();
        boolean[] refuse = {true};
        HostedPlayersReporter flaky = new HostedPlayersReporter(() -> new HashMap<>(online), envelope -> {
            if (refuse[0]) return false;
            accepted.add(envelope.getHostedPlayers());
            return true;
        }, new RecordingPluginLogger(), now::get);

        flaky.connected();
        refuse[0] = false;
        flaky.flush();

        assertTrue(accepted.get(0).getReplace());
    }

    @Test
    void aReconnectReplacesTheListAgain() {
        online.put(UUID.randomUUID(), "lobby");
        reporter.connected();
        reporter.disconnected();
        sent.clear();

        reporter.connected();

        assertTrue(sent.get(0).getReplace());
        assertEquals(1, sent.get(0).getJoinedUuidsCount());
    }

    @Test
    void aFailingPlayerListIsReportedAtDebugAndNotThrown() {
        RecordingPluginLogger logger = new RecordingPluginLogger();
        HostedPlayersReporter failing = new HostedPlayersReporter(this::failingList, envelope -> true, logger, now::get);

        failing.connected();
        failing.flush();

        assertEquals(2, logger.debugs().size());
    }

    private void drainAll() {
        for (int round = 0; round < 100; round++) reporter.flush();
    }

    private List<PlayerPlacement> placements() {
        List<PlayerPlacement> placements = new ArrayList<>();
        for (HostedPlayersEvent event : sent) placements.addAll(event.getPlacementsList());
        return placements;
    }

    private static PlayerPlacement placement(UUID player, String server) {
        return PlayerPlacement.newBuilder().setMinecraftUuid(player.toString()).setServerName(server).build();
    }

    private Map<UUID, String> failingList() {
        throw new IllegalStateException("players are being loaded");
    }
}
