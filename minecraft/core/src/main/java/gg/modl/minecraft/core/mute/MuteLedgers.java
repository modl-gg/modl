package gg.modl.minecraft.core.mute;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public final class MuteLedgers implements AutoCloseable {
    private final List<MuteTransitionListener> listeners = new CopyOnWriteArrayList<>();
    private final MuteExpiryClock clock;
    private final Consumer<RuntimeException> failures;

    private MuteLedgers(MuteExpiryClock clock, Consumer<RuntimeException> failures) {
        this.clock = clock;
        this.failures = failures;
    }

    public static MuteLedgers started(Consumer<RuntimeException> failures) {
        return new MuteLedgers(MuteExpiryClock.started(failures), failures);
    }

    public static MuteLedgers unscheduled() {
        return new MuteLedgers(MuteExpiryClock.stopped(), failure -> { });
    }

    public MuteLedger create(UUID player) {
        return new MuteLedger(player, this);
    }

    public Runnable listen(MuteTransitionListener listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    MuteExpiryClock clock() {
        return clock;
    }

    void publish(List<MuteTransition> transitions) {
        for (MuteTransition transition : transitions) {
            for (MuteTransitionListener listener : listeners) {
                try {
                    listener.onMuteTransition(transition);
                } catch (RuntimeException failure) {
                    failures.accept(failure);
                }
            }
        }
    }

    @Override
    public void close() {
        clock.close();
        listeners.clear();
    }
}
