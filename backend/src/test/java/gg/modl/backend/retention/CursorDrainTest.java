package gg.modl.backend.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class CursorDrainTest {
    private static final int BATCH = 10;

    private final List<@Nullable Integer> cursors = new ArrayList<>();

    @Test
    void aRunFollowsTheCursorUntilItEndsAndTheNextRunBeginsAtTheStart() {
        CursorDrain<Integer> drain = drain(10);

        assertThat(drain.run(this::threePages)).isEqualTo(3L);
        assertThat(drain.run(this::threePages)).isEqualTo(3L);

        assertThat(cursors).containsExactly(null, 1, 2, null, 1, 2);
    }

    @Test
    void aRunThatStoppedEarlyIsContinuedByTheNextOneAndWrapsToTheStart() {
        CursorDrain<Integer> drain = drain(2);

        for (int run = 0; run < 3; run++) {
            drain.run(this::threePages);
        }

        assertThat(cursors).containsExactly(null, 1, 2, null, 1);
    }

    @Test
    void rowsBehindALargeHeldPrefixAreReachedAndRowsReleasedInThePrefixAreReachedAgain() {
        TreeSet<Integer> stored = new TreeSet<>(IntStream.range(0, 100).boxed().toList());
        TreeSet<Integer> held = new TreeSet<>(IntStream.range(0, 95).boxed().toList());
        CursorDrain<Integer> drain = drain(3);
        CursorStep<Integer> step = (after, limit) -> {
            List<Integer> page = (after == null ? stored : stored.tailSet(after, false)).stream().limit(limit).toList();
            List<Integer> free = page.stream().filter(row -> !held.contains(row)).toList();
            free.forEach(stored::remove);
            return new Step(free.size(), page.size() < limit ? Optional.empty() : Optional.of(page.getLast()));
        };

        for (int run = 0; run < 4; run++) {
            drain.run(step);
        }
        assertThat(stored).isEqualTo(held);

        held.remove(5);
        drain.run(step);
        assertThat(stored).isEqualTo(held);
    }

    @Test
    void aPauseBeforeTheFirstBatchKeepsThePosition() {
        AtomicBoolean running = new AtomicBoolean(true);
        CursorDrain<Integer> drain = new TimedDrain(BATCH, 1, Duration.ofMinutes(2), () -> 0L, running::get).byCursor();

        drain.run(this::threePages);
        running.set(false);
        assertThat(drain.run(this::threePages)).isZero();
        running.set(true);
        drain.run(this::threePages);

        assertThat(cursors).containsExactly(null, 1);
    }

    @Test
    void aFailedRunIsFollowedByOneFromTheStart() {
        CursorDrain<Integer> drain = drain(1);
        drain.run(this::threePages);

        assertThatThrownBy(() -> drain.run((after, limit) -> {
            throw new IllegalStateException("The storage does not answer");
        })).isInstanceOf(IllegalStateException.class);
        drain.run(this::threePages);

        assertThat(cursors).containsExactly(null, null);
    }

    private Step threePages(@Nullable Integer after, int limit) {
        cursors.add(after);
        int position = after == null ? 0 : after;
        return new Step(1, position < 2 ? Optional.of(position + 1) : Optional.empty());
    }

    private static CursorDrain<Integer> drain(int batchesPerRun) {
        return new TimedDrain(BATCH, batchesPerRun, Duration.ofMinutes(2), () -> 0L, () -> true).byCursor();
    }

    private record Step(long deleted, Optional<Integer> next) implements CursorBatch<Integer> {
    }
}
