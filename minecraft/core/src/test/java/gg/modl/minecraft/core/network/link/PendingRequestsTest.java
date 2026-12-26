package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.util.Futures;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PendingRequestsTest {
    private static final long TIMEOUT = 1_000;
    private static final String TIMED_OUT = "timed out", NOT_SENT = "not sent", LINK_LOST = "link lost", ANSWER = "answer";

    private final ManualScheduledExecutor scheduler = new ManualScheduledExecutor();
    private final PendingRequests<String> requests = new PendingRequests<>(scheduler);

    @Test
    void anUnansweredRequestTimesOutOnce() {
        List<String> answers = new ArrayList<>();
        Futures.whenSucceeded(submit("r1"), answers::add, new RecordingPluginLogger());

        scheduler.advance(TIMEOUT - 1);
        assertTrue(answers.isEmpty());
        scheduler.advance(1);
        requests.answer("r1", ANSWER);

        assertEquals(Collections.singletonList(TIMED_OUT), answers);
    }

    @Test
    void anAnswerCompletesItsRequestAndCancelsTheTimeout() {
        CompletableFuture<String> request = submit("r1");
        CompletableFuture<String> other = submit("r2");

        requests.answer("r1", ANSWER);

        assertEquals(ANSWER, request.join());
        assertFalse(other.isDone());
        assertEquals(1, scheduler.queued());
    }

    @Test
    void anAnswerThatArrivesWhileSendingCancelsTheTimeoutToo() {
        CompletableFuture<String> request = requests.submit("r1", TIMEOUT, TIMED_OUT, NOT_SENT, () -> {
            requests.answer("r1", ANSWER);
            return true;
        });

        assertEquals(ANSWER, request.join());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aRequestThatCannotBeSentAnswersAtOnce() {
        CompletableFuture<String> refused = requests.submit("r1", TIMEOUT, TIMED_OUT, NOT_SENT, () -> false);
        CompletableFuture<String> failed = requests.submit("r2", TIMEOUT, TIMED_OUT, NOT_SENT, () -> {
            throw new IllegalStateException("closed");
        });

        assertEquals(NOT_SENT, refused.join());
        assertEquals(NOT_SENT, failed.join());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aFullTableRefusesTheNextRequestWithoutSendingIt() {
        List<String> sent = new ArrayList<>();
        for (int index = 0; index < PendingRequests.MAX_PENDING; index++) assertFalse(submit("r" + index).isDone());

        CompletableFuture<String> refused = requests.submit("extra", TIMEOUT, TIMED_OUT, NOT_SENT, () -> sent.add("extra"));

        assertEquals(NOT_SENT, refused.join());
        assertTrue(sent.isEmpty());

        requests.answer("r0", ANSWER);
        assertFalse(submit("next").isDone());
    }

    @Test
    void aLostLinkAnswersEveryRequestAndLeavesNothingBehind() {
        CompletableFuture<String> first = submit("r1");
        CompletableFuture<String> second = submit("r2");

        requests.failAll(LINK_LOST);

        assertEquals(LINK_LOST, first.join());
        assertEquals(LINK_LOST, second.join());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aStoppedSchedulerAnswersAtOnceWithoutSending() {
        List<String> sent = new ArrayList<>();
        scheduler.shutdown();

        CompletableFuture<String> request = requests.submit("r1", TIMEOUT, TIMED_OUT, NOT_SENT, () -> sent.add("r1"));

        assertEquals(NOT_SENT, request.join());
        assertTrue(sent.isEmpty());
    }

    private CompletableFuture<String> submit(String requestId) {
        return requests.submit(requestId, TIMEOUT, TIMED_OUT, NOT_SENT, () -> true);
    }
}
