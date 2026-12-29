package gg.modl.update.release;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class KeyRevocations {
    public static final KeyRevocations NONE = new KeyRevocations(new TreeMap<String, Set<String>>());

    private final Map<String, Set<String>> revokersByKey;

    private KeyRevocations(Map<String, Set<String>> revokersByKey) {
        this.revokersByKey = revokersByKey;
    }

    public static KeyRevocations of(Map<String, ? extends Set<String>> revokersByKey) {
        Map<String, Set<String>> copy = new TreeMap<String, Set<String>>();
        for (Map.Entry<String, ? extends Set<String>> entry : revokersByKey.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableSet(new TreeSet<String>(entry.getValue())));
        }
        return new KeyRevocations(copy);
    }

    public Set<String> keys() {
        return Collections.unmodifiableSet(revokersByKey.keySet());
    }

    public Set<String> revokers(String key) {
        Set<String> revokers = revokersByKey.get(key);
        return revokers == null ? Collections.<String>emptySet() : revokers;
    }

    public boolean isEmpty() {
        return revokersByKey.isEmpty();
    }

    public KeyRevocations plus(KeyRevocations other) {
        Map<String, Set<String>> merged = new TreeMap<String, Set<String>>();
        for (KeyRevocations revocations : new KeyRevocations[] {this, other}) {
            for (Map.Entry<String, Set<String>> entry : revocations.revokersByKey.entrySet()) {
                Set<String> revokers = merged.get(entry.getKey());
                if (revokers == null) {
                    revokers = new TreeSet<String>();
                    merged.put(entry.getKey(), revokers);
                }
                revokers.addAll(entry.getValue());
            }
        }
        return of(merged);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof KeyRevocations && ((KeyRevocations) other).revokersByKey.equals(revokersByKey);
    }

    @Override
    public int hashCode() {
        return revokersByKey.hashCode();
    }

    @Override
    public String toString() {
        return revokersByKey.toString();
    }
}
