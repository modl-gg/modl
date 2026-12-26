package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.fixtures.NetworkEnvelopeFixtures;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceMuteRosterReconcilerTest {
    private final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    private final VoiceMuteRosterReconciler reconciler = new VoiceMuteRosterReconciler(roster);
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test
    void aMemberEnforcesTheSharedNetworkRosterBytes() {
        reconciler.roster(NetworkEnvelopeFixtures.MEMBER_VOICE_ROSTER.envelope().getVoiceMuteRoster());

        assertEquals(VoiceMuteRoster.PERMANENT, roster.mutedUntil(UUID.fromString(NetworkEnvelopeFixtures.STAFF)));
    }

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
    void aRoundSentAgainWithAnotherPageCountStartsOver() {
        reconciler.roster(page("network", "e1", 2, 0, 2, entry(first, null)));

        reconciler.roster(page("network", "e1", 2, 0, 3, entry(first, null)));
        reconciler.roster(page("network", "e1", 2, 1, 3, entry(second, null)));
        assertTrue(roster.snapshot().isEmpty());

        reconciler.roster(page("network", "e1", 2, 2, 3));
        assertTrue(roster.isMuted(first, 0));
        assertTrue(roster.isMuted(second, 0));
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
    void theSourceNameDoesNotSplitTheRosterIntoSeveralLists() {
        reconciler.roster(page("proxy-a", "e1", 1, 0, 1, entry(first, null)));

        reconciler.roster(page("proxy-b", "e1", 2, 0, 1, entry(second, null)));

        assertFalse(roster.isMuted(first, 0));
        assertTrue(roster.isMuted(second, 0));
    }

    @Test
    void anEntryWithoutAValidPlayerIsSkipped() {
        reconciler.roster(page("network", "e1", 1, 0, 1, VoiceMuteEntry.newBuilder().setMinecraftUuid("not-a-uuid").build(),
                entry(first, null)));

        assertEquals(1, roster.snapshot().size());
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
