package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.DelayQueue;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class MuteExpiryClock implements AutoCloseable {
    static final String THREAD_NAME = "modl-mute-expiry";
    private static final long RECHECK_MILLIS = 1L;

    private final DelayQueue<Expiry> queue = new DelayQueue<>();
    private final @Nullable Thread thread;
    private final Consumer<RuntimeException> failures;

    private MuteExpiryClock(boolean running, Consumer<RuntimeException> failures) {
        this.failures = failures;
        this.thread = running ? new Thread(this::run, THREAD_NAME) : null;
        if (thread != null) {
            thread.setDaemon(true);
            thread.start();
        }
    }

    public static MuteExpiryClock started(Consumer<RuntimeException> failures) {
        return new MuteExpiryClock(true, failures);
    }

    public static MuteExpiryClock stopped() {
        return new MuteExpiryClock(false, failure -> { });
    }

    @Nullable Ticket schedule(MuteLedger ledger, MuteSlot slot, SimplePunishment punishment) {
        Long expiration = punishment.getExpiration();
        if (thread == null || expiration == null) return null;
        Expiry expiry = new Expiry(ledger, slot, punishment, expiration);
        queue.add(expiry);
        return expiry;
    }

    int pending() {
        return queue.size();
    }

    @Override
    public void close() {
        if (thread != null) thread.interrupt();
        queue.clear();
    }

    private void run() {
        Thread current = Thread.currentThread();
        while (!current.isInterrupted()) {
            Expiry due;
            try {
                due = queue.take();
            } catch (InterruptedException stopped) {
                current.interrupt();
                return;
            }
            fire(due);
        }
    }

    private void fire(Expiry due) {
        try {
            if (due.punishment.isExpired()) {
                due.ledger.expire(due.slot, due.punishment);
            } else {
                queue.add(due.later(System.currentTimeMillis() + RECHECK_MILLIS));
            }
        } catch (RuntimeException failure) {
            failures.accept(failure);
        }
    }

    interface Ticket {
        void cancel();
    }

    private final class Expiry implements Delayed, Ticket {
        private final MuteLedger ledger;
        private final MuteSlot slot;
        private final SimplePunishment punishment;
        private final long dueAt;

        private Expiry(MuteLedger ledger, MuteSlot slot, SimplePunishment punishment, long dueAt) {
            this.ledger = ledger;
            this.slot = slot;
            this.punishment = punishment;
            this.dueAt = dueAt;
        }

        private Expiry later(long at) {
            return new Expiry(ledger, slot, punishment, at);
        }

        @Override
        public long getDelay(TimeUnit unit) {
            return unit.convert(dueAt - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
        }

        @Override
        public int compareTo(Delayed other) {
            if (other instanceof Expiry) return Long.compare(dueAt, ((Expiry) other).dueAt);
            return Long.compare(getDelay(TimeUnit.MILLISECONDS), other.getDelay(TimeUnit.MILLISECONDS));
        }

        @Override
        public void cancel() {
            queue.remove(this);
        }
    }
}
