package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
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
        assertEquals(MuteTransition.Cause.APPLIED, transitions.get(0).getCause());
        assertEquals(MuteTransition.Cause.APPLIED, transitions.get(1).getCause());
        assertEquals(MuteTransition.Cause.CHANGED, transitions.get(2).getCause());
        assertEquals(MuteSlot.VOICE, transitions.get(3).getSlot());
        assertEquals(MuteTransition.Cause.ENDED, transitions.get(3).getCause());
        assertTrue(transitions.get(3).ended());
    }

    @Test
    void aReplacementLandsOnlyInSlotsThatDidNotChangeMeanwhile() {
        MuteLedger ledger = unscheduled().create(player);
        SimplePunishment admitted = mute("admitted", true, true, null);
        ledger.admit(new MuteSnapshot(admitted, admitted));
        SimplePunishment meanwhile = mute("meanwhile", false, true, null);
        ledger.apply(meanwhile);

        SimplePunishment fresh = mute("fresh", true, true, null);
        ledger.replaceIfStill(new MuteSnapshot(admitted, admitted), new MuteSnapshot(fresh, fresh));

        assertSame(fresh, ledger.chat());
        assertSame(meanwhile, ledger.voice());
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
            if (transition.getCause() != MuteTransition.Cause.EXPIRED) return;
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
        assertEquals(2, ledgers.clock().pending());

        ledger.end("timed");
        assertEquals(0, ledgers.clock().pending());

        ledger.apply(mute("again", true, false, System.currentTimeMillis() + ONE_HOUR));
        ledger.close();
        ledger.apply(mute("after", true, false, System.currentTimeMillis() + ONE_HOUR));

        assertEquals(0, ledgers.clock().pending());
        assertEquals(Collections.emptyList(), ledger.scheduledSlots());
    }

    @Test
    void listenersRunOutsideTheLedgerLock() throws Exception {
        MuteLedgers ledgers = unscheduled();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        List<MuteSnapshot> seen = new ArrayList<>();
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
        assertEquals("chat", seen.get(0).getChat().getId());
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
}
