package gg.modl.backend.infrastructure.retry;

import gg.modl.backend.infrastructure.util.FailureTraces;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class UntilStored {
    static final Duration RETRY_DELAY = Duration.ofSeconds(15);

    private final RetryPause pause;

    public boolean run(BooleanSupplier stopRequested, Runnable write) {
        while (!stopRequested.getAsBoolean()) {
            try {
                write.run();
                return true;
            } catch (RuntimeException failure) {
                log.error("The result of a background job could not be stored. The next try is in {} seconds.",
                    RETRY_DELAY.toSeconds(), FailureTraces.withoutMessages(failure));
                if (!pause.waited(RETRY_DELAY, stopRequested)) {
                    return false;
                }
            }
        }
        return false;
    }
}
