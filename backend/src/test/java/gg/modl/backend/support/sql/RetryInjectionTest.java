package gg.modl.backend.support.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.unit.WriteAttemptHook;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RetryInjectionTest {
    private static final Duration PLANNED = Duration.ofMillis(40);

    @TempDir
    Path directory;

    @Test
    void onlyAnInjectedConflictShortensThePause() {
        RetryInjection injection = new RetryInjection();
        List<Duration> pauses = new ArrayList<>();
        try {
            injection.beforeCommit(1);
        } catch (ConcurrentUpdateException injected) {
            pauses.add(injection.pauseBeforeRetry(injected, PLANNED));
        }
        pauses.add(injection.pauseBeforeRetry(new ConcurrentUpdateException("real"), PLANNED));

        assertThat(pauses).containsExactly(RetryInjection.INJECTED_PAUSE, PLANNED);
    }

    @Test
    void productionKeepsThePlannedPause() {
        assertThat(WriteAttemptHook.NONE.pauseBeforeRetry(new ConcurrentUpdateException("real"), PLANNED)).isEqualTo(PLANNED);
    }

    @Test
    void aConflictPlansAPauseOfFiveToFiftyMilliseconds() {
        PlannedPauses hook = new PlannedPauses();
        try (SqlTestDatabase database = SqlTestDatabase.start(TestDialects.SQLITE, directory, hook)) {
            database.unitOfWork().write(() -> { });
        }

        assertThat(hook.planned).singleElement()
            .satisfies(pause -> assertThat(pause).isBetween(Duration.ofMillis(5), Duration.ofMillis(50)));
    }

    private static final class PlannedPauses implements WriteAttemptHook {
        private final List<Duration> planned = new ArrayList<>();

        @Override
        public void beforeCommit(int attempt) {
            if (attempt == 1) {
                throw new ConcurrentUpdateException("real");
            }
        }

        @Override
        public Duration pauseBeforeRetry(RuntimeException conflict, Duration pause) {
            planned.add(pause);
            return pause;
        }
    }
}
