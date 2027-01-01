package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.EventTask;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class EventTaskRun implements Continuation {
    private final AtomicInteger resumed = new AtomicInteger();
    private final CountDownLatch firstResume = new CountDownLatch(1);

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

    boolean awaitResumed(long seconds) throws InterruptedException {
        return firstResume.await(seconds, TimeUnit.SECONDS) && isResumed();
    }

    @Override
    public void resume() {
        resumed.incrementAndGet();
        firstResume.countDown();
    }

    @Override
    public void resumeWithException(Throwable failure) {
        throw new AssertionError("the event continued with a failure", failure);
    }
}
