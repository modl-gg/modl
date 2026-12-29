package gg.modl.backend.ticket.service;

import static gg.modl.backend.ticket.TicketHarness.NOW;
import static gg.modl.backend.ticket.TicketHarness.reply;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.data.TicketReply;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class TicketReplyAppenderConcurrencyTest {
    private static final String TICKET = "SUPPORT-100001";
    private static final String LOCKED = "locked";
    private static final long WAIT_SECONDS = 60;
    private static final long BLOCKED_MILLIS = 750;

    @TempDir
    Path dataDirectory;

    @ExternalDialectTest
    void concurrentPlayerRepliesNeverOverfillTheThread(DialectTarget target) throws Exception {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            List<TicketReply> replies = IntStream.range(0, TicketInputLimits.MAX_THREAD_REPLIES_FOR_PLAYERS - 1)
                .mapToObj(index -> reply("r" + index).build())
                .toList();
            harness.insert(ticket(TICKET).replies(new ArrayList<>(replies)));
            TicketReplyAppender appender = harness.appender();
            CountDownLatch firstAppended = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);
            ExecutorService threads = Executors.newFixedThreadPool(2);
            try {
                Future<?> first = threads.submit(() -> harness.database().unitOfWork().write(() -> {
                    appender.appendPlayerReply(TICKET, reply("first").build(), LOCKED, NOW);
                    firstAppended.countDown();
                    awaitRelease(releaseFirst);
                }));
                assertTrue(firstAppended.await(WAIT_SECONDS, TimeUnit.SECONDS));

                Future<?> second = threads.submit(() -> harness.database().unitOfWork().write(() -> {
                    appender.appendPlayerReply(TICKET, reply("second").build(), LOCKED, NOW);
                }));
                assertThrows(TimeoutException.class, () -> second.get(BLOCKED_MILLIS, TimeUnit.MILLISECONDS));

                releaseFirst.countDown();
                first.get(WAIT_SECONDS, TimeUnit.SECONDS);
                ExecutionException refused = assertThrows(ExecutionException.class,
                    () -> second.get(WAIT_SECONDS, TimeUnit.SECONDS));
                ConflictException conflict = assertInstanceOf(ConflictException.class, refused.getCause());
                assertEquals(TicketInputLimits.THREAD_FULL, conflict.getMachineCode());
            } finally {
                releaseFirst.countDown();
                threads.shutdownNow();
            }

            assertEquals(TicketInputLimits.MAX_THREAD_REPLIES_FOR_PLAYERS, harness.stored(TICKET).getReplies().size());
        }
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            if (!release.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("The first reply was never released");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
