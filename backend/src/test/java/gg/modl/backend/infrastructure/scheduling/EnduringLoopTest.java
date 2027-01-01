package gg.modl.backend.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class EnduringLoopTest {
    @Test
    void anOutOfMemoryErrorDoesNotEndTheLoop() throws InterruptedException {
        CountDownLatch turns = new CountDownLatch(2);
        Thread loop = Thread.ofVirtual().start(() -> EnduringLoop.run(() -> true, () -> {
            turns.countDown();
            if (turns.getCount() > 0) {
                throw new OutOfMemoryError("simulated");
            }
            Thread.sleep(Long.MAX_VALUE);
        }));

        assertThat(turns.await(20, TimeUnit.SECONDS)).isTrue();
        loop.interrupt();
        assertThat(loop.join(Duration.ofSeconds(20))).isTrue();
    }
}
