package gg.modl.minecraft.core.chat.verdict;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyChatVerdictsTest {
    private static final String EMOJI = "\uD83D\uDE00";

    private final AtomicLong nanos = new AtomicLong();
    private final ProxyChatVerdicts verdicts = new ProxyChatVerdicts(nanos::get);
    private final UUID player = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @Test
    void aDeniedMessageIsCancelledOnceAndOnlyForItsSender() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "hello there");

        assertFalse(verdicts.consumeDenial(other, ProxyVerdictChannel.CHAT, "hello there"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "hello there"));
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "hello there"));
    }

    @Test
    void anAllowedMessageIsNeverCancelledEvenAfterADenialOfAnotherText() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "muted words");

        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "something else"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "muted words"));
    }

    @Test
    void whitespaceTheServerNormalisesStillMatches() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "  hello    there ");

        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "hello there"));
    }

    @Test
    void commandsMatchWithOrWithoutTheirSlashAndOldClientsSendCommandsAsChat() {
        verdicts.deny(player, ProxyVerdictChannel.COMMAND, "msg Steve hi");
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.COMMAND, "/msg Steve hi"));

        verdicts.deny(player, ProxyVerdictChannel.CHAT, "/msg Steve hi");
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.COMMAND, "/msg Steve hi"));
    }

    @Test
    void chatAndCommandDenialsDoNotMix() {
        verdicts.deny(player, ProxyVerdictChannel.COMMAND, "spawn");

        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "spawn"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.COMMAND, "/spawn"));
    }

    @Test
    void aTruncatedLongMessageStillMatches() {
        String longText = String.join("", Collections.nCopies(30, "words "));
        verdicts.deny(player, ProxyVerdictChannel.CHAT, longText);

        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, longText.substring(0, 100)));
    }

    @Test
    void anEmojiSplitByTheOldServerLimitStillMatches() {
        String denied = repeated("A", 99) + EMOJI + repeated("B", 10);
        verdicts.deny(player, ProxyVerdictChannel.CHAT, denied);

        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, repeated("A", 98) + "?"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, repeated("A", 99) + "?"));
    }

    @Test
    void textPaddedUpToTheOldServerLimitStillMatchesOnceItIsTrimmed() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "insult" + repeated(" ", 94) + "B");
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "insult"));

        verdicts.deny(player, ProxyVerdictChannel.CHAT, repeated(" ", 93) + "insult" + EMOJI);
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "insult?"));
    }

    @Test
    void aCommandIsCutAfterTheSlashTheServerAdds() {
        verdicts.deny(player, ProxyVerdictChannel.COMMAND, "me " + repeated("A", 95) + EMOJI + repeated("B", 15));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.COMMAND, "/me " + repeated("A", 95) + "?"));

        verdicts.deny(player, ProxyVerdictChannel.COMMAND, "me insult" + repeated(" ", 90) + "B");
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.COMMAND, "/me insult"));

        verdicts.deny(player, ProxyVerdictChannel.CHAT, "/me insult" + repeated(" ", 90) + "B");
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.COMMAND, "/me insult"));
    }

    @Test
    void aShortAllowedMessageNeverUsesUpTheDenialOfALongOne() {
        String denied = repeated("A", 99) + EMOJI + repeated("B", 10);
        verdicts.deny(player, ProxyVerdictChannel.CHAT, denied);

        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "AAA"));
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "?"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, denied));
    }

    @Test
    void aShortDenialNeverCancelsALongAllowedMessage() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "AAA");

        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, repeated("A", 99) + "?"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "AAA"));
    }

    @Test
    void aDenialWithoutTextCoversTheNextMessage() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, null);

        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "anything"));
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "anything"));
    }

    @Test
    void oldDenialsExpireAndForgettingAPlayerDropsThem() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "late");
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(61));
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "late"));

        verdicts.deny(player, ProxyVerdictChannel.CHAT, "left");
        verdicts.forget(player);
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "left"));
    }

    @Test
    void aLateVerdictAfterQuitIsDroppedOnceItExpires() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "before quit");
        verdicts.forget(player);
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "late verdict");
        assertEquals(1, verdicts.trackedPlayers());

        nanos.addAndGet(ProxyChatVerdicts.DENIAL_LIFETIME_NANOS + 1);
        verdicts.deny(other, ProxyVerdictChannel.CHAT, "someone else");

        assertEquals(1, verdicts.trackedPlayers());
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "late verdict"));
        assertTrue(verdicts.consumeDenial(other, ProxyVerdictChannel.CHAT, "someone else"));
    }

    @Test
    void aPlayerWithALiveDenialIsKeptWhenOthersAreSwept() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "still pending");
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(30));
        verdicts.deny(other, ProxyVerdictChannel.COMMAND, "spawn");

        assertEquals(2, verdicts.trackedPlayers());
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "still pending"));
    }

    @Test
    void aVerdictSweepsOnlyThePlayersWhoseDenialsCameDue() {
        List<UUID> crowd = new ArrayList<>();
        for (int index = 0; index < 1000; index++) {
            UUID tracked = UUID.randomUUID();
            crowd.add(tracked);
            verdicts.deny(tracked, ProxyVerdictChannel.CHAT, "message " + index);
        }
        assertEquals(1000, verdicts.scheduledExpiries());

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(30));
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "fresh");
        assertEquals(1001, verdicts.trackedPlayers());

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(31));
        verdicts.deny(other, ProxyVerdictChannel.CHAT, "later");

        assertEquals(2, verdicts.trackedPlayers());
        assertEquals(2, verdicts.scheduledExpiries());
        assertFalse(verdicts.consumeDenial(crowd.get(0), ProxyVerdictChannel.CHAT, "message 0"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "fresh"));
    }

    @Test
    void aPlayerDeniedManyTimesHoldsOneScheduledExpiry() {
        for (int index = 0; index < 500; index++) {
            nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(100));
            verdicts.deny(player, ProxyVerdictChannel.CHAT, "spam " + index);
        }

        assertEquals(1, verdicts.scheduledExpiries());
        assertEquals(1, verdicts.trackedPlayers());
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "spam 499"));
    }

    @Test
    void aPlayerWhoQuitAndReturnedIsNotKeptByTheEarlierExpiry() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "before quit");
        verdicts.forget(player);
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(30));
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "after return");

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(31));
        verdicts.deny(other, ProxyVerdictChannel.CHAT, "unrelated");
        assertEquals(2, verdicts.trackedPlayers());
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "after return"));

        nanos.addAndGet(ProxyChatVerdicts.DENIAL_LIFETIME_NANOS + 1);
        verdicts.deny(other, ProxyVerdictChannel.CHAT, "sweep");
        assertEquals(1, verdicts.trackedPlayers());
        assertEquals(1, verdicts.scheduledExpiries());
    }

    @Test
    void aRescheduledPlayerNeverWaitsBehindALaterOne() {
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "first");
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(30));
        verdicts.deny(player, ProxyVerdictChannel.CHAT, "second");
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(10));
        verdicts.deny(other, ProxyVerdictChannel.CHAT, "other");
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(21));
        UUID third = UUID.randomUUID();
        verdicts.deny(third, ProxyVerdictChannel.CHAT, "keeps the queue moving");
        assertEquals(3, verdicts.trackedPlayers());

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(40));
        verdicts.deny(third, ProxyVerdictChannel.CHAT, "again");
        assertEquals(2, verdicts.trackedPlayers());
        assertFalse(verdicts.consumeDenial(other, ProxyVerdictChannel.CHAT, "other"));

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(21));
        verdicts.deny(third, ProxyVerdictChannel.CHAT, "once more");

        assertEquals(1, verdicts.trackedPlayers());
        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "second"));
    }

    @Test
    void theNumberOfPendingDenialsIsBounded() {
        for (int index = 0; index <= ProxyChatVerdicts.MAX_PENDING_PER_CHANNEL; index++) {
            verdicts.deny(player, ProxyVerdictChannel.CHAT, "message " + index);
        }

        assertFalse(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "message 0"));
        assertTrue(verdicts.consumeDenial(player, ProxyVerdictChannel.CHAT, "message " + ProxyChatVerdicts.MAX_PENDING_PER_CHANNEL));
    }

    private static String repeated(String text, int times) {
        return String.join("", Collections.nCopies(times, text));
    }
}
