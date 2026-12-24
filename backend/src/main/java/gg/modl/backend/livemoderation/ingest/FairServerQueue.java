package gg.modl.backend.livemoderation.ingest;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.ToLongFunction;

public final class FairServerQueue<T> {
    private final long capacity;
    private final ToLongFunction<T> weigher;
    private final Map<String, Deque<T>> queues = new LinkedHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition nonEmpty = lock.newCondition();
    private int size;
    private long weight;
    private long dropped;

    public FairServerQueue(int capacity) {
        this(capacity, item -> 1L);
    }

    public FairServerQueue(long capacity, ToLongFunction<T> weigher) {
        this.capacity = Math.max(1, capacity);
        this.weigher = weigher;
    }

    public boolean offer(String server, T item) {
        long added = weigher.applyAsLong(item);
        lock.lock();
        try {
            if (weight + added > capacity) {
                dropped++;
                return false;
            }
            queues.computeIfAbsent(server, ignored -> new ArrayDeque<>()).addLast(item);
            size++;
            weight += added;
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

    public long weight() {
        lock.lock();
        try {
            return weight;
        } finally {
            lock.unlock();
        }
    }

    public Optional<T> first(Comparator<T> order) {
        lock.lock();
        try {
            return queues.values().stream().map(Deque::peekFirst).filter(Objects::nonNull).min(order);
        } finally {
            lock.unlock();
        }
    }

    public long capacity() {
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
            weight = 0;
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
        weight -= weigher.applyAsLong(item);
        return item;
    }
}
