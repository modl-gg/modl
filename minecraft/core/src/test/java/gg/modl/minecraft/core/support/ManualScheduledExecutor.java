package gg.modl.minecraft.core.support;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.Delayed;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class ManualScheduledExecutor extends AbstractExecutorService implements ScheduledExecutorService {
    private final List<Task> tasks = new ArrayList<>();
    private long now;
    private long sequence;
    private boolean shutdown;

    public void advance(long millis) {
        long target;
        synchronized (this) {
            target = now + millis;
        }
        Task next;
        while ((next = takeDue(target)) != null) next.command.run();
        synchronized (this) {
            now = target;
        }
    }

    public void runDue() {
        advance(0);
    }

    public synchronized int queued() {
        return tasks.size();
    }

    private synchronized Task takeDue(long target) {
        Task earliest = null;
        for (Task task : tasks) {
            if (task.dueAt > target) continue;
            if (earliest == null || task.compareTo(earliest) < 0) earliest = task;
        }
        if (earliest == null) return null;
        tasks.remove(earliest);
        now = Math.max(now, earliest.dueAt);
        earliest.done = true;
        return earliest;
    }

    @Override
    public synchronized void execute(Runnable command) {
        if (shutdown) throw new RejectedExecutionException("stopped");
        tasks.add(new Task(command, now, sequence++));
    }

    @Override
    public synchronized ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
        if (shutdown) throw new RejectedExecutionException("stopped");
        Task task = new Task(command, now + unit.toMillis(delay), sequence++);
        tasks.add(task);
        return task;
    }

    @Override
    public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable command, long initialDelay, long period, TimeUnit unit) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay, long delay, TimeUnit unit) {
        throw new UnsupportedOperationException();
    }

    @Override
    public synchronized void shutdown() {
        shutdown = true;
    }

    @Override
    public synchronized List<Runnable> shutdownNow() {
        shutdown = true;
        tasks.clear();
        return Collections.emptyList();
    }

    @Override
    public synchronized boolean isShutdown() {
        return shutdown;
    }

    @Override
    public synchronized boolean isTerminated() {
        return shutdown && tasks.isEmpty();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
        return isTerminated();
    }

    private final class Task implements ScheduledFuture<Object> {
        private final Runnable command;
        private final long dueAt;
        private final long order;
        private boolean cancelled;
        private boolean done;

        private Task(Runnable command, long dueAt, long order) {
            this.command = command;
            this.dueAt = dueAt;
            this.order = order;
        }

        @Override
        public long getDelay(TimeUnit unit) {
            synchronized (ManualScheduledExecutor.this) {
                return unit.convert(dueAt - now, TimeUnit.MILLISECONDS);
            }
        }

        @Override
        public int compareTo(Delayed other) {
            Task task = (Task) other;
            if (dueAt != task.dueAt) return Long.compare(dueAt, task.dueAt);
            return Long.compare(order, task.order);
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            synchronized (ManualScheduledExecutor.this) {
                if (done) return false;
                cancelled = true;
                done = true;
                tasks.remove(this);
                return true;
            }
        }

        @Override
        public boolean isCancelled() {
            synchronized (ManualScheduledExecutor.this) {
                return cancelled;
            }
        }

        @Override
        public boolean isDone() {
            synchronized (ManualScheduledExecutor.this) {
                return done;
            }
        }

        @Override
        public Object get() {
            return null;
        }

        @Override
        public Object get(long timeout, TimeUnit unit) {
            return null;
        }
    }
}
