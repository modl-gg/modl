package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.EventTask;

import java.util.concurrent.atomic.AtomicInteger;

final class EventTaskRun implements Continuation {
    private final AtomicInteger resumed = new AtomicInteger();

    private EventTaskRun() {
    }

    static EventTaskRun of(EventTask task) {
        EventTaskRun run = new EventTaskRun();
        task.execute(run);
        return run;
    }

    boolean isResumed() {
        return resumed.get() == 1;
    }

    @Override
    public void resume() {
        resumed.incrementAndGet();
    }

    @Override
    public void resumeWithException(Throwable failure) {
        throw new AssertionError("the event continued with a failure", failure);
    }
}
