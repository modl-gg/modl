package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.coyote.CloseNowException;
import org.junit.jupiter.api.Test;

class TransferPaceTest {
    private static final int SECOND_OF_BYTES = (int) TransferPace.SLOWEST_BYTES_PER_SECOND;

    private final AtomicLong clock = new AtomicLong();
    private final TransferPace pace = new TransferPace(clock::get);

    @Test
    void aTrickledTransferIsCutOff() throws CloseNowException {
        pace.moved(1, waiting(TransferPace.HEAD_START));
        long since = waiting(Duration.ofSeconds(1));

        assertThatThrownBy(() -> pace.moved(1, since)).isInstanceOf(CloseNowException.class);
    }

    @Test
    void aLongTransferAtASlowButSteadyPaceFinishes() {
        for (int second = 0; second < Duration.ofHours(1).toSeconds(); second++) {
            long since = waiting(Duration.ofSeconds(1));
            assertThatCode(() -> pace.moved(SECOND_OF_BYTES, since)).doesNotThrowAnyException();
        }
    }

    @Test
    void timeTheServerNeedsIsNotHeldAgainstTheClient() throws CloseNowException {
        pace.moved(1, waiting(TransferPace.HEAD_START));
        clock.addAndGet(Duration.ofMinutes(5).toNanos());

        assertThatCode(() -> pace.moved(1, pace.now())).doesNotThrowAnyException();
    }

    private long waiting(Duration time) {
        long since = clock.get();
        clock.addAndGet(time.toNanos());
        return since;
    }
}
