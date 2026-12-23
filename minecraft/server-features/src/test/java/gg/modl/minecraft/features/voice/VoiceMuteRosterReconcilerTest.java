package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.voice.VoiceExemptions;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.core.voice.VoicePlayers;
import gg.modl.proto.modl.v1.VoiceExemptionsEvent;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceMuteRosterReconcilerTest {
    private static final VoicePlayers NO_PLAYERS = new VoicePlayers() {
        @Override
        public void runForPlayer(UUID player, Runnable task) {
            task.run();
        }

        @Override
        public void sendActionBar(UUID player, ChatText text) {
        }

        @Override
        public void sendMessage(UUID player, ChatText text) {
        }

        @Override
        public boolean hasPermission(UUID player, String node) {
            return false;
        }
    };

    private final VoiceMuteRoster roster = new VoiceMuteRoster();
    private final VoiceExemptions exemptions = new VoiceExemptions(NO_PLAYERS);
    private final VoiceMuteRosterReconciler reconciler = new VoiceMuteRosterReconciler(roster, exemptions);
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test
    void aCompleteRosterReplacesWhatTheMemberEnforces() {
        roster.mute(second, VoiceMuteRoster.PERMANENT);

        reconciler.roster(page("network", "e1", 1, 0, 1, entry(first, 5_000L)));

        assertEquals(5_000L, roster.mutedUntil(first));
        assertFalse(roster.isMuted(second, 0));
    }

    @Test
    void pagesApplyOnlyTogetherAndAStaleRevisionOfTheSameEpochIsIgnored() {
        reconciler.roster(page("network", "e1", 2, 0, 2, entry(first, null)));
        assertFalse(roster.isMuted(first, 0));

        reconciler.roster(page("network", "e1", 2, 1, 2, entry(second, null)));
        assertTrue(roster.isMuted(first, 0));
        assertTrue(roster.isMuted(second, 0));

        reconciler.roster(page("network", "e1", 1, 0, 1));
        assertTrue(roster.isMuted(first, 0));
    }

    @Test
    void afterAReconnectARoundOfTheSameEpochAppliesOnlyAboveTheLastRevision() {
        reconciler.roster(page("network", "e1", 7, 0, 1, entry(first, null)));

        reconciler.roster(page("network", "e1", 1, 0, 1, entry(second, null)));
        assertTrue(roster.isMuted(first, 0));
        assertFalse(roster.isMuted(second, 0));

        reconciler.roster(page("network", "e1", 8, 0, 1, entry(second, null)));
        assertFalse(roster.isMuted(first, 0));
        assertTrue(roster.isMuted(second, 0));
    }

    @Test
    void aNewEpochStartsOverEvenWithALowerRevision() {
        reconciler.roster(page("network", "e1", 9, 0, 1, entry(first, null)));

        reconciler.roster(page("network", "e2", 1, 0, 1));

        assertFalse(roster.isMuted(first, 0));
    }

    @Test
    void sourcesAreMergedAndARetiredSourceLiftsOnlyItsOwnMutes() {
        reconciler.roster(page("proxy-a", "a", 1, 0, 1, entry(first, 1_000L)));
        reconciler.roster(page("proxy-b", "b", 1, 0, 1, entry(first, 9_000L), entry(second, null)));
        assertEquals(9_000L, roster.mutedUntil(first));

        reconciler.roster(VoiceMuteRosterEvent.newBuilder().setSourceInstanceId("proxy-b").setEpoch("b").setPageCount(1)
                .setRetired(true).build());

        assertEquals(1_000L, roster.mutedUntil(first));
        assertFalse(roster.isMuted(second, 0));
    }

    @Test
    void anEntryWithoutAValidPlayerIsSkipped() {
        reconciler.roster(page("network", "e1", 1, 0, 1, VoiceMuteEntry.newBuilder().setMinecraftUuid("not-a-uuid").build(),
                entry(first, null)));

        assertEquals(1, roster.snapshot().size());
    }

    @Test
    void exemptionsApplyOncePagedTogetherAndNewerRevisionsReplaceThem() {
        reconciler.exemptions(VoiceExemptionsEvent.newBuilder().setRevision(1).setPage(0).setPageCount(2)
                .addExemptUuids(first.toString()).build());
        assertFalse(exemptions.isExempt(first));

        reconciler.exemptions(VoiceExemptionsEvent.newBuilder().setRevision(1).setPage(1).setPageCount(2)
                .addExemptUuids(second.toString()).build());
        assertTrue(exemptions.isExempt(first));
        assertTrue(exemptions.isExempt(second));

        reconciler.exemptions(VoiceExemptionsEvent.newBuilder().setRevision(2).setPage(0).setPageCount(1)
                .addExemptUuids(second.toString()).build());
        assertFalse(exemptions.isExempt(first));

        reconciler.exemptions(VoiceExemptionsEvent.newBuilder().setRevision(1).setPage(0).setPageCount(1).build());
        assertTrue(exemptions.isExempt(second));
    }

    private static VoiceMuteEntry entry(UUID player, Long until) {
        VoiceMuteEntry.Builder entry = VoiceMuteEntry.newBuilder().setMinecraftUuid(player.toString());
        if (until != null) entry.setUntilMs(until);
        return entry.build();
    }

    private static VoiceMuteRosterEvent page(String source, String epoch, long revision, int page, int pageCount,
                                             VoiceMuteEntry... entries) {
        VoiceMuteRosterEvent.Builder event = VoiceMuteRosterEvent.newBuilder().setSourceInstanceId(source).setEpoch(epoch)
                .setRevision(revision).setPage(page).setPageCount(pageCount);
        for (VoiceMuteEntry entry : entries) event.addEntries(entry);
        return event.build();
    }
}
