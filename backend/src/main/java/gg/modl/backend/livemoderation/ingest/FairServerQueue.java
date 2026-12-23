package gg.modl.backend.livemoderation.ingest;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public final class FairServerQueue<T> {
    private final int capacity;
    private final Map<String, Deque<T>> queues = new LinkedHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition nonEmpty = lock.newCondition();
    private int size;
    private long dropped;

    public FairServerQueue(int capacity) {
        this.capacity = Math.max(1, capacity);
    }

    public boolean offer(String server, T item) {
        lock.lock();
        try {
            if (size >= capacity) {
                dropped++;
                return false;
            }
            queues.computeIfAbsent(server, ignored -> new ArrayDeque<>()).addLast(item);
            size++;
            nonEmpty.signal();
            return true;
        } finally {
            lock.unlock();
        }
    }

    public Optional<T> poll(long timeout, TimeUnit unit) throws InterruptedException {
        long remaining = unit.toNanos(timeout);
        lock.lock();
        try {
            while (size == 0) {
                if (remaining <= 0) {
                    return Optional.empty();
                }
                remaining = nonEmpty.awaitNanos(remaining);
            }
            return Optional.of(takeNextInRotation());
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return size;
        } finally {
            lock.unlock();
        }
    }

    public int capacity() {
        return capacity;
    }

    public long takeDropped() {
        lock.lock();
        try {
            long taken = dropped;
            dropped = 0;
            return taken;
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            queues.clear();
            size = 0;
        } finally {
            lock.unlock();
        }
    }

    private T takeNextInRotation() {
        Iterator<Map.Entry<String, Deque<T>>> servers = queues.entrySet().iterator();
        Map.Entry<String, Deque<T>> first = servers.next();
        servers.remove();
        T item = first.getValue().pollFirst();
        if (!first.getValue().isEmpty()) {
            queues.put(first.getKey(), first.getValue());
        }
        size--;
        if (item == null) {
            throw new IllegalStateException("A server queue in the rotation was empty");
        }
        return item;
    }
}
