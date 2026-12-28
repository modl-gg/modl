package gg.modl.minecraft.core.voice;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceMuteRosterTest {
    private final List<RuntimeException> failures = new ArrayList<>();
    private final VoiceMuteRoster roster = new VoiceMuteRoster(failures::add);
    private final List<String> changes = new ArrayList<>();
    private final UUID player = UUID.randomUUID();

    @Test
    void aMuteHoldsUntilItsEndAndAPermanentOneForever() {
        roster.mute(player, 2_000);

        assertTrue(roster.isMuted(player, 1_999));
        assertFalse(roster.isMuted(player, 2_000));

        roster.mute(player, VoiceMuteRoster.PERMANENT);
        assertTrue(roster.isMuted(player, Long.MAX_VALUE - 1));
    }

    @Test
    void listenersHearOnlyTheStartAndTheEndOfAMuteAndTheRevisionMovesOnEveryChange() {
        roster.listen((changed, muted) -> changes.add(changed + " " + muted));

        roster.mute(player, 2_000);
        long afterMute = roster.revision();
        roster.mute(player, 2_000);
        assertEquals(afterMute, roster.revision());
        roster.mute(player, 3_000);
        roster.unmute(player);
        roster.unmute(player);

        assertEquals(3, roster.revision());
        assertEquals(Arrays.asList(player + " true", player + " false"), changes);
    }

    @Test
    void aMuteThatEndedLeavesTheRosterOnceAndARenewedOneStays() {
        UUID renewed = UUID.randomUUID();
        roster.mute(player, 2_000);
        roster.mute(renewed, 2_000);
        roster.mute(renewed, 9_000);
        roster.listen((changed, muted) -> changes.add(changed + " " + muted));

        roster.expire(1_999);
        assertTrue(changes.isEmpty());
        roster.expire(2_000);
        roster.expire(2_001);

        assertEquals(Collections.singletonList(player + " false"), changes);
        assertEquals(Collections.singletonMap(renewed, 9_000L), roster.snapshot());
    }

    @Test
    void replacingTheRosterReportsWhoWasAddedAndWhoWasLifted() {
        UUID lifted = UUID.randomUUID();
        roster.mute(lifted, VoiceMuteRoster.PERMANENT);
        roster.listen((changed, muted) -> changes.add(changed + " " + muted));
        Map<UUID, Long> next = new HashMap<>();
        next.put(player, 5_000L);

        roster.replaceAll(next);
        long revision = roster.revision();
        roster.replaceAll(next);

        assertEquals(revision, roster.revision());
        assertTrue(changes.contains(lifted + " false"));
        assertTrue(changes.contains(player + " true"));
        assertEquals(next, roster.snapshot());
    }

    @Test
    void aFailingListenerIsReportedAndDoesNotStopTheOthers() {
        roster.listen((changed, muted) -> {
            throw new IllegalStateException("broken");
        });
        roster.listen((changed, muted) -> changes.add("heard"));

        roster.mute(player, VoiceMuteRoster.PERMANENT);

        assertEquals(1, changes.size());
        assertEquals(1, failures.size());
        assertEquals("broken", failures.get(0).getMessage());
    }
}
