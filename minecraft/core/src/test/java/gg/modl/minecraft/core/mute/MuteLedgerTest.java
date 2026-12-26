package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MuteLedgerTest {
    private static final long ONE_HOUR = TimeUnit.HOURS.toMillis(1);

    private final UUID player = UUID.randomUUID();
    private final List<MuteLedgers> opened = new ArrayList<>();

    @AfterEach
    void closeLedgers() {
        opened.forEach(MuteLedgers::close);
    }

    @Test
    void overlappingMutesResolvePerSlot() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment chatOnly = mute("chat", true, false, null);
        SimplePunishment voiceOnly = mute("voice", false, true, null);

        ledger.apply(chatOnly);
        ledger.apply(voiceOnly);

        assertSame(chatOnly, ledger.chat());
        assertSame(voiceOnly, ledger.voice());

        ledger.end("chat");

        assertNull(ledger.chat());
        assertSame(voiceOnly, ledger.voice());
    }

    @Test
    void aVoiceOnlyMuteDoesNotMuteChat() {
        MuteLedger ledger = unscheduled().create(player);

        ledger.apply(mute("voice", false, true, null));

        assertFalse(ledger.isChatMuted());
        assertTrue(ledger.holds("voice"));
    }

    @Test
    void aMuteOfAnOlderBackendMutesOnlyChat() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment legacy = new SimplePunishment("MUTE", "MUTE", null, "Spam", "legacy", null, null, null, true, 1, false, true, false);

        ledger.apply(legacy);

        assertSame(legacy, ledger.chat());
        assertNull(ledger.voice());
    }

    @Test
    void applyingAMuteAgainWithFewerChannelsEndsTheSlotItLeft() {
        MuteLedgers ledgers = unscheduled();
        List<MuteTransition> transitions = record(ledgers);
        MuteLedger ledger = ledgers.create(player);

        ledger.apply(mute("both", true, true, null));
        ledger.apply(mute("both", true, false, null));

        assertEquals("both", ledger.chat().getId());
        assertNull(ledger.voice());
        assertEquals(4, transitions.size());
        for (MuteTransition kept : transitions.subList(0, 3)) assertFalse(kept.ended());
        assertEquals(MuteSlot.VOICE, transitions.get(3).getSlot());
        assertTrue(transitions.get(3).ended());
    }

    @Test
    void aReconcileDropsOnlyMutesThatDidNotChangeMeanwhile() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment admitted = mute("admitted", true, true, null);
        ledger.admit(Collections.singletonList(admitted));
        MuteLedger.Snapshot atRequest = ledger.snapshot();
        SimplePunishment meanwhile = mute("meanwhile", false, true, null);
        ledger.apply(meanwhile);

        SimplePunishment fresh = mute("fresh", true, true, null);
        List<SimplePunishment> arriving = ledger.reconcile(atRequest, Collections.singletonList(fresh));

        assertEquals(Collections.singletonList(fresh), arriving);
        assertFalse(ledger.holds("admitted"));
        assertTrue(ledger.holds("meanwhile"));
        assertSame(fresh, ledger.chat());
    }

    @Test
    void aReconcileDoesNotBringBackAMuteThatEndedMeanwhile() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment admitted = mute("admitted", true, false, null);
        ledger.admit(Collections.singletonList(admitted));
        MuteLedger.Snapshot atRequest = ledger.snapshot();
        ledger.end("admitted");

        List<SimplePunishment> arriving = ledger.reconcile(atRequest, Collections.singletonList(admitted));

        assertTrue(arriving.isEmpty());
        assertNull(ledger.chat());
    }

    @Test
    void aReconcileDoesNotBringBackAMuteThatArrivedAndEndedDuringTheRequest() {
        MuteLedger ledger = unscheduled().create(player);
        MuteLedger.Snapshot atRequest = ledger.snapshot();
        SimplePunishment pardoned = mute("pardoned", true, false, null);
        ledger.apply(pardoned);
        ledger.end("pardoned");

        List<SimplePunishment> arriving = ledger.reconcile(atRequest, Collections.singletonList(pardoned));

        assertTrue(arriving.isEmpty());
        assertNull(ledger.chat());
    }

    @Test
    void aMuteRemovedBeforeTheRequestCanReturn() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment voiceOnly = mute("voice", false, true, null);
        ledger.apply(voiceOnly);
        ledger.apply(mute("voice", false, false, null));
        MuteLedger.Snapshot atRequest = ledger.snapshot();

        ledger.reconcile(atRequest, Collections.singletonList(voiceOnly));

        assertSame(voiceOnly, ledger.voice());
    }

    @Test
    void aSnapshotOfAnotherLedgerTreatsEveryRemovalHereAsNewer() {
        MuteLedgers ledgers = unscheduled();
        MuteLedger busy = ledgers.create(player);
        for (int round = 0; round < 5; round++) {
            busy.apply(mute("earlier", true, false, null));
            busy.end("earlier");
        }
        MuteLedger.Snapshot earlier = busy.snapshot();
        MuteLedger ledger = ledgers.create(player);
        SimplePunishment pardoned = mute("pardoned", true, false, null);
        ledger.apply(pardoned);
        ledger.end("pardoned");

        ledger.reconcile(earlier, Collections.singletonList(pardoned));
        ledger.reconcile(MuteLedger.Snapshot.NONE, Collections.singletonList(pardoned));

        assertNull(ledger.chat());
    }

    @Test
    void aReconcileDoesNotUndoADurationChangeMadeDuringTheRequest() {
        MuteLedger ledger = unscheduled().create(player);
        long weekAway = System.currentTimeMillis() + 7 * 24 * ONE_HOUR;
        SimplePunishment admitted = mute("muted", true, true, weekAway);
        ledger.admit(Collections.singletonList(admitted));
        MuteLedger.Snapshot heldAtRequest = ledger.snapshot();
        ledger.changeDuration("muted", System.currentTimeMillis() + ONE_HOUR);
        SimplePunishment shortened = ledger.chat();

        List<SimplePunishment> arriving = ledger.reconcile(heldAtRequest,
            Collections.singletonList(mute("muted", true, true, weekAway)));

        assertTrue(arriving.isEmpty());
        assertSame(shortened, ledger.chat());
    }

    @Test
    void aReconcileDoesNotReplaceAMutePushedDuringTheRequest() {
        MuteLedger ledger = unscheduled().create(player);
        MuteLedger.Snapshot heldAtRequest = ledger.snapshot();
        SimplePunishment pushed = mute("pushed", true, false, null);
        ledger.apply(pushed);

        List<SimplePunishment> arriving = ledger.reconcile(heldAtRequest,
            Collections.singletonList(mute("pushed", true, true, null)));

        assertTrue(arriving.isEmpty());
        assertSame(pushed, ledger.chat());
        assertNull(ledger.voice());
    }

    @Test
    void aMuteHeldEarlierInTheSessionDoesNotArriveAgain() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment voiceOnly = mute("voice", false, true, null);
        ledger.admit(Collections.singletonList(voiceOnly));

        ledger.reconcile(ledger.snapshot(), Collections.<SimplePunishment>emptyList());
        assertNull(ledger.voice());

        List<SimplePunishment> arriving = ledger.reconcile(ledger.snapshot(),
            Collections.singletonList(mute("voice", false, true, null)));

        assertTrue(arriving.isEmpty());
        assertEquals("voice", ledger.voice().getId());
    }

    @Test
    void theFirstReconcileIsTheStateAndOnlyLaterMutesArrive() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment held = mute("held", true, false, null);
        assertFalse(ledger.isKnown());

        List<SimplePunishment> first = ledger.reconcile(ledger.snapshot(), Collections.singletonList(held));

        assertTrue(first.isEmpty());
        assertTrue(ledger.isKnown());
        assertSame(held, ledger.chat());
        SimplePunishment issued = mute("issued", false, true, null);
        assertEquals(Collections.singletonList(issued),
            ledger.reconcile(ledger.snapshot(), Arrays.asList(held, issued)));
    }

    @Test
    void anEmptyFirstReconcileMakesTheLedgerKnown() {
        MuteLedger ledger = unscheduled().create(player);

        ledger.reconcile(ledger.snapshot(), Collections.<SimplePunishment>emptyList());

        assertTrue(ledger.isKnown());
        SimplePunishment issued = mute("issued", true, false, null);
        assertEquals(Collections.singletonList(issued),
            ledger.reconcile(ledger.snapshot(), Collections.singletonList(issued)));
    }

    @Test
    void aPushedMuteLeavesTheLedgerUnknownAndAnAdmissionSettlesIt() {
        MuteLedger ledger = unscheduled().create(player);

        ledger.apply(mute("pushed", true, false, null));
        assertFalse(ledger.isKnown());
        ledger.admit(Collections.<SimplePunishment>emptyList());

        assertTrue(ledger.isKnown());
        assertTrue(ledger.isChatMuted());
    }

    @Test
    void anUnchangedExpiryIsNoTransition() {
        MuteLedgers ledgers = unscheduled();
        MuteLedger ledger = ledgers.create(player);
        ledger.apply(mute("chat", true, false, null));
        List<MuteTransition> transitions = record(ledgers);

        ledger.changeDuration("chat", null);

        assertTrue(transitions.isEmpty());
    }

    @Test
    void closingEndsEveryHeldSlotAndIgnoresLaterChanges() {
        MuteLedgers ledgers = unscheduled();
        MuteLedger ledger = ledgers.create(player);
        ledger.apply(mute("both", true, true, null));
        List<MuteTransition> transitions = record(ledgers);

        ledger.close();
        ledger.apply(mute("late", true, false, null));

        assertEquals(2, transitions.size());
        for (MuteTransition transition : transitions) assertTrue(transition.ended());
        assertNull(ledger.chat());
        assertTrue(ledger.snapshot().mutes().isEmpty());
    }

    @Test
    void theEarliestIssuedStartedMuteHoldsEachSlot() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment later = issued("later", true, true, null, 2_000L);
        SimplePunishment earlier = issued("earlier", true, false, null, 1_000L);

        ledger.apply(later);
        ledger.apply(earlier);

        assertSame(earlier, ledger.chat());
        assertSame(later, ledger.voice());
    }

    @Test
    void theChatSlotPassesToTheNextCoveringMuteWhenItsHolderExpires() throws InterruptedException {
        MuteLedgers ledgers = started();
        List<MuteTransition> transitions = record(ledgers);
        CountDownLatch handedOver = new CountDownLatch(1);
        ledgers.listen(transition -> {
            if (transition.getSlot() == MuteSlot.CHAT && transition.getTo() != null && "both".equals(transition.getTo().getId())) {
                handedOver.countDown();
            }
        });
        MuteLedger ledger = ledgers.create(player);
        SimplePunishment chatOnly = issued("chat", true, false, System.currentTimeMillis() + 200, 1_000L);
        SimplePunishment both = issued("both", true, true, System.currentTimeMillis() + ONE_HOUR, 2_000L);

        ledger.apply(chatOnly);
        ledger.apply(both);
        assertSame(chatOnly, ledger.held(MuteSlot.CHAT));
        assertSame(both, ledger.held(MuteSlot.VOICE));

        assertTrue(handedOver.await(5, TimeUnit.SECONDS));
        assertSame(both, ledger.held(MuteSlot.CHAT));
        assertTrue(ledger.isChatMuted());
        assertFalse(ledger.holds("chat"));
        MuteTransition handover = transitions.get(transitions.size() - 1);
        assertSame(chatOnly, handover.getFrom());
        assertSame(both, handover.getTo());
        assertFalse(handover.ended());
    }

    @Test
    void theChatSlotPassesToTheNextCoveringMuteWhenItsHolderIsPardoned() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment both = issued("both", true, true, null, 2_000L);
        ledger.apply(issued("chat", true, false, null, 1_000L));
        ledger.apply(both);

        ledger.end("chat");

        assertSame(both, ledger.chat());
        assertSame(both, ledger.voice());
    }

    @Test
    void aMuteThatCoversNoChannelLeavesTheLedger() {
        MuteLedger ledger = unscheduled().create(player);
        ledger.apply(mute("voice", false, true, null));

        ledger.apply(mute("voice", false, false, null));

        assertFalse(ledger.holds("voice"));
        assertNull(ledger.voice());
    }

    @Test
    void aDurationChangeKeepsTheChannels() {
        MuteLedger ledger = unscheduled().create(player);
        ledger.apply(mute("both", true, true, System.currentTimeMillis() + ONE_HOUR));

        ledger.changeDuration("both", null);

        assertTrue(ledger.chat().isPermanent());
        assertTrue(ledger.voice().isPermanent());
        assertTrue(ledger.voice().mutesVoice());
    }

    @Test
    void anExpiredMuteIsGoneOnRead() {
        MuteLedger ledger = unscheduled().create(player);

        ledger.apply(mute("old", true, true, System.currentTimeMillis() - 1));

        assertNull(ledger.chat());
        assertTrue(ledger.active().isEmpty());
    }

    @Test
    void anExpiryFiresWithinOneSecondWithoutAnyRead() throws InterruptedException {
        MuteLedgers ledgers = started();
        CountDownLatch expired = new CountDownLatch(2);
        AtomicLong lastExpiry = new AtomicLong();
        ledgers.listen(transition -> {
            if (!transition.ended()) return;
            lastExpiry.set(System.currentTimeMillis());
            expired.countDown();
        });
        MuteLedger ledger = ledgers.create(player);
        long expiresAt = System.currentTimeMillis() + 200;

        ledger.apply(mute("short", true, true, expiresAt));

        assertTrue(expired.await(5, TimeUnit.SECONDS));
        assertTrue(lastExpiry.get() - expiresAt < TimeUnit.SECONDS.toMillis(1));
        assertNull(ledger.held(MuteSlot.CHAT));
        assertNull(ledger.held(MuteSlot.VOICE));
    }

    @Test
    void endingOrClosingCancelsTheScheduledExpiries() {
        MuteLedgers ledgers = started();
        MuteLedger ledger = ledgers.create(player);
        ledger.apply(mute("timed", true, true, System.currentTimeMillis() + ONE_HOUR));
        assertEquals(1, ledgers.clock().pending());

        ledger.end("timed");
        assertEquals(0, ledgers.clock().pending());

        ledger.apply(mute("again", true, false, System.currentTimeMillis() + ONE_HOUR));
        ledger.close();
        ledger.apply(mute("after", true, false, System.currentTimeMillis() + ONE_HOUR));

        assertEquals(0, ledgers.clock().pending());
        assertEquals(0, ledger.scheduledExpiries());
    }

    @Test
    void listenersRunOutsideTheLedgerLock() throws Exception {
        MuteLedgers ledgers = unscheduled();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        List<MuteLedger.Snapshot> seen = new ArrayList<>();
        MuteLedger ledger = ledgers.create(player);
        ledgers.listen(transition -> {
            try {
                seen.add(reader.submit(ledger::snapshot).get(1, TimeUnit.SECONDS));
            } catch (Exception failure) {
                throw new IllegalStateException(failure);
            }
        });

        try {
            ledger.apply(mute("chat", true, false, null));
        } finally {
            reader.shutdownNow();
        }

        assertEquals(1, seen.size());
        assertEquals("chat", seen.get(0).mutes().get(0).getId());
    }

    @Test
    void aFailingListenerDoesNotStopTheOthers() {
        List<RuntimeException> failures = new ArrayList<>();
        MuteLedgers ledgers = MuteLedgers.started(failures::add);
        opened.add(ledgers);
        List<MuteTransition> transitions = record(ledgers);
        ledgers.listen(transition -> {
            throw new IllegalStateException("listener");
        });
        Runnable stop = ledgers.listen(transition -> transitions.add(transition));

        ledgers.create(player).apply(mute("chat", true, false, null));
        stop.run();

        assertEquals(2, transitions.size());
        assertEquals(1, failures.size());
    }

    private MuteLedgers unscheduled() {
        MuteLedgers ledgers = MuteLedgers.unscheduled();
        opened.add(ledgers);
        return ledgers;
    }

    private MuteLedgers started() {
        MuteLedgers ledgers = MuteLedgers.started(failure -> { });
        opened.add(ledgers);
        return ledgers;
    }

    private static List<MuteTransition> record(MuteLedgers ledgers) {
        List<MuteTransition> transitions = Collections.synchronizedList(new ArrayList<>());
        ledgers.listen(transitions::add);
        return transitions;
    }

    private static SimplePunishment mute(String id, boolean chat, boolean voice, Long expiration) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false, chat, voice);
    }

    private static SimplePunishment issued(String id, boolean chat, boolean voice, Long expiration, long issuedAt) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, issuedAt, null, true, 1, false, chat, voice);
    }
}
