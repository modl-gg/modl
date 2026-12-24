package gg.modl.backend.livemoderation.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class FairServerQueueTest {
    @Test
    void aBusyServerCannotStarveAQuietOne() throws InterruptedException {
        FairServerQueue<String> queue = new FairServerQueue<>(100);
        for (int index = 0; index < 5; index++) {
            queue.offer("busy", "busy-" + index);
        }
        queue.offer("quiet", "quiet-0");

        List<String> taken = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            taken.add(queue.poll(0, TimeUnit.MILLISECONDS).orElseThrow());
        }

        assertThat(taken).contains("quiet-0");
    }

    @Test
    void linesOverTheCapacityAreDroppedAndCounted() {
        FairServerQueue<String> queue = new FairServerQueue<>(2);

        assertThat(queue.offer("a", "1")).isTrue();
        assertThat(queue.offer("b", "2")).isTrue();
        assertThat(queue.offer("a", "3")).isFalse();

        assertThat(queue.size()).isEqualTo(2);
        assertThat(queue.takeDropped()).isEqualTo(1);
        assertThat(queue.takeDropped()).isZero();
    }

    @Test
    void aWeighedQueueIsBoundedByTheWeightOfItsItems() throws InterruptedException {
        FairServerQueue<String> queue = new FairServerQueue<>(5L, String::length);

        assertThat(queue.offer("a", "abc")).isTrue();
        assertThat(queue.offer("b", "abc")).isFalse();
        assertThat(queue.offer("b", "ab")).isTrue();
        assertThat(queue.weight()).isEqualTo(5);

        assertThat(queue.poll(0, TimeUnit.MILLISECONDS)).contains("abc");
        assertThat(queue.weight()).isEqualTo(2);
        assertThat(queue.first(Comparator.naturalOrder())).contains("ab");
        queue.clear();
        assertThat(queue.weight()).isZero();
        assertThat(queue.first(Comparator.naturalOrder())).isEmpty();
    }

    @Test
    void anEmptyQueueReturnsNothingAfterTheTimeout() throws InterruptedException {
        FairServerQueue<String> queue = new FairServerQueue<>(1);

        assertThat(queue.poll(1, TimeUnit.MILLISECONDS)).isEqualTo(Optional.empty());
    }

    @Test
    void clearingEmptiesEveryServer() throws InterruptedException {
        FairServerQueue<String> queue = new FairServerQueue<>(4);
        queue.offer("a", "1");
        queue.offer("b", "2");

        queue.clear();

        assertThat(queue.size()).isZero();
        assertThat(queue.poll(0, TimeUnit.MILLISECONDS)).isEmpty();
        assertThat(queue.offer("a", "3")).isTrue();
    }
}
