package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class AhoCorasick {
    interface Sink {
        void match(int pattern, int end);
    }

    private static final int ROOT = 0;
    private static final int ABSENT = -1;
    private static final int CODE_POINT_BITS = 21;
    private static final long EMPTY_KEY = -1L;
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;
    private static final int HASH_SHIFT = 32;
    private static final int[] NO_OUTPUTS = new int[0];

    private final long[] keys;
    private final int[] targets;
    private final int mask;
    private final int[] failure;
    private final int[] dictionary;
    private final int[][] outputs;

    private AhoCorasick(long[] keys, int[] targets, int[] failure, int[] dictionary, int[][] outputs) {
        this.keys = keys;
        this.targets = targets;
        this.mask = keys.length - 1;
        this.failure = failure;
        this.dictionary = dictionary;
        this.outputs = outputs;
    }

    static AhoCorasick build(List<int[]> patterns) {
        Trie trie = new Trie();
        for (int pattern = 0; pattern < patterns.size(); pattern++) {
            trie.insert(patterns.get(pattern), pattern);
        }
        return trie.compile();
    }

    void scan(NormalizedText text, Sink sink) {
        int state = ROOT;
        for (int i = 0; i < text.runs(); i++) {
            state = step(state, text.keyAt(i), i + 1, sink);
        }
    }

    void scan(String text, Sink sink) {
        int state = ROOT;
        int position = 0;
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            index += Character.charCount(codePoint);
            position++;
            state = step(state, codePoint, position, sink);
        }
    }

    private int step(int state, int codePoint, int end, Sink sink) {
        int current = state;
        int next = next(current, codePoint);
        while (next == ABSENT && current != ROOT) {
            current = failure[current];
            next = next(current, codePoint);
        }
        current = next == ABSENT ? ROOT : next;
        for (int output = outputs[current].length > 0 ? current : dictionary[current]; output != ABSENT; output = dictionary[output]) {
            for (int pattern : outputs[output]) {
                sink.match(pattern, end);
            }
        }
        return current;
    }

    private int next(int state, int codePoint) {
        long key = key(state, codePoint);
        for (int slot = slot(key, mask); ; slot = (slot + 1) & mask) {
            long stored = keys[slot];
            if (stored == key) {
                return targets[slot];
            }
            if (stored == EMPTY_KEY) {
                return ABSENT;
            }
        }
    }

    private static long key(int state, int codePoint) {
        return ((long) state << CODE_POINT_BITS) | codePoint;
    }

    private static int slot(long key, int mask) {
        return (int) ((key * HASH_MULTIPLIER) >>> HASH_SHIFT) & mask;
    }

    private static final class Trie {
        private final List<List<int[]>> children = new ArrayList<>();
        private final List<List<Integer>> patternsEndingAt = new ArrayList<>();
        private final Map<Long, Integer> edges = new HashMap<>();

        Trie() {
            addNode();
        }

        void insert(int[] pattern, int index) {
            int state = ROOT;
            for (int codePoint : pattern) {
                Integer child = edges.get(key(state, codePoint));
                if (child == null) {
                    int created = addNode();
                    edges.put(key(state, codePoint), created);
                    children.get(state).add(new int[]{codePoint, created});
                    state = created;
                } else {
                    state = child;
                }
            }
            patternsEndingAt.get(state).add(index);
        }

        AhoCorasick compile() {
            int nodes = children.size();
            int[] failure = new int[nodes];
            int[] dictionary = new int[nodes];
            int[][] outputs = new int[nodes][];
            for (int node = 0; node < nodes; node++) {
                outputs[node] = toArray(patternsEndingAt.get(node));
            }
            dictionary[ROOT] = ABSENT;
            Deque<Integer> queue = new ArrayDeque<>();
            for (int[] edge : children.get(ROOT)) {
                failure[edge[1]] = ROOT;
                dictionary[edge[1]] = ABSENT;
                queue.add(edge[1]);
            }
            while (!queue.isEmpty()) {
                int node = queue.remove();
                for (int[] edge : children.get(node)) {
                    int child = edge[1];
                    int fallback = failure[node];
                    Integer target = edges.get(key(fallback, edge[0]));
                    while (target == null && fallback != ROOT) {
                        fallback = failure[fallback];
                        target = edges.get(key(fallback, edge[0]));
                    }
                    failure[child] = target == null || target == child ? ROOT : target;
                    int suffix = failure[child];
                    dictionary[child] = outputs[suffix].length > 0 ? suffix : dictionary[suffix];
                    queue.add(child);
                }
            }
            int capacity = Integer.highestOneBit(Math.max(1, edges.size()) * 2 + 1) * 2;
            long[] keys = new long[capacity];
            int[] targets = new int[capacity];
            Arrays.fill(keys, EMPTY_KEY);
            int mask = capacity - 1;
            for (int node = 0; node < nodes; node++) {
                for (int[] edge : children.get(node)) {
                    long key = key(node, edge[0]);
                    int slot = slot(key, mask);
                    while (keys[slot] != EMPTY_KEY) {
                        slot = (slot + 1) & mask;
                    }
                    keys[slot] = key;
                    targets[slot] = edge[1];
                }
            }
            return new AhoCorasick(keys, targets, failure, dictionary, outputs);
        }

        private int addNode() {
            children.add(new ArrayList<int[]>());
            patternsEndingAt.add(new ArrayList<Integer>());
            return children.size() - 1;
        }

        private static int[] toArray(List<Integer> values) {
            if (values.isEmpty()) {
                return NO_OUTPUTS;
            }
            int[] array = new int[values.size()];
            for (int i = 0; i < array.length; i++) {
                array[i] = values.get(i);
            }
            return array;
        }
    }
}
