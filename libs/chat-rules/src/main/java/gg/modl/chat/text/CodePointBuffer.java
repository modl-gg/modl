package gg.modl.chat.text;

import java.util.Arrays;

final class CodePointBuffer {
    private static final int INITIAL_CAPACITY = 64;

    private final int limit;
    private int[] values;
    private int size;

    CodePointBuffer(int limit) {
        this.limit = limit;
        this.values = new int[Math.min(limit, INITIAL_CAPACITY)];
    }

    boolean add(int codePoint) {
        if (size == limit) {
            return false;
        }
        if (size == values.length) {
            values = Arrays.copyOf(values, Math.min(limit, values.length * 2));
        }
        values[size++] = codePoint;
        return true;
    }

    boolean isFull() {
        return size == limit;
    }

    boolean isEmpty() {
        return size == 0;
    }

    int size() {
        return size;
    }

    int get(int index) {
        return values[index];
    }

    int last() {
        return values[size - 1];
    }

    void replaceLast(int codePoint) {
        values[size - 1] = codePoint;
    }

    void removeLast() {
        size--;
    }

    void clear() {
        size = 0;
    }

    int[] toArray() {
        return Arrays.copyOf(values, size);
    }

    @Override
    public String toString() {
        return new String(values, 0, size);
    }
}
