package gg.modl.minecraft.replay.recording;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class CodecPool<T> implements AutoCloseable {
    private final int capacity;
    private final Supplier<T> factory;
    private final Consumer<T> reset;
    private final Consumer<T> end;
    private final Deque<T> idle = new ArrayDeque<>();
    private boolean closed;

    CodecPool(int capacity, Supplier<T> factory, Consumer<T> reset, Consumer<T> end) {
        this.capacity = capacity;
        this.factory = factory;
        this.reset = reset;
        this.end = end;
    }

    T acquire() {
        T codec;
        synchronized (this) {
            codec = idle.pollFirst();
        }
        return codec == null ? factory.get() : codec;
    }

    void recycle(T codec) {
        reset.accept(codec);
        synchronized (this) {
            if (!closed && idle.size() < capacity) {
                idle.addFirst(codec);
                return;
            }
        }
        end.accept(codec);
    }

    synchronized int idleCount() {
        return idle.size();
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            for (T codec : idle) end.accept(codec);
            idle.clear();
        }
    }
}
