package gg.modl.backend.network;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

final class RetiringSources<S> {
    private final Clock clock;
    private final Map<String, Held<S>> byInstance = new LinkedHashMap<>();

    RetiringSources(Clock clock) {
        this.clock = clock;
    }

    S claim(String instanceId, CoreIdentity core, String connectionId, Supplier<S> fresh) {
        Held<S> held = byInstance.get(instanceId);
        if (held == null || !held.core.equals(core)) {
            held = new Held<>(core, fresh.get(), connectionId);
            byInstance.put(instanceId, held);
        }
        held.takenBy(connectionId);
        return held.source;
    }

    Optional<S> find(String instanceId) {
        return Optional.ofNullable(byInstance.get(instanceId)).map(held -> held.source);
    }

    List<S> all() {
        return byInstance.values().stream().map(held -> held.source).toList();
    }

    List<S> open() {
        return byInstance.values().stream().filter(held -> held.retireAt == null).map(held -> held.source).toList();
    }

    List<S> closed() {
        return byInstance.values().stream().filter(held -> held.retireAt != null).map(held -> held.source).toList();
    }

    boolean isEmpty() {
        return byInstance.isEmpty();
    }

    void closed(String connectionId) {
        Instant retireAt = clock.instant().plus(NetworkLimits.RETIRE_AFTER);
        for (Held<S> held : byInstance.values()) {
            if (held.connectionId.equals(connectionId) && held.retireAt == null) {
                held.retireAt = retireAt;
            }
        }
    }

    List<S> joined(String instanceId, CoreIdentity core, String connectionId) {
        Held<S> returning = byInstance.get(instanceId);
        if (returning != null && returning.core.equals(core)) {
            returning.takenBy(connectionId);
        }
        return removeWhere(held -> held.retireAt != null && held.core.equals(core));
    }

    List<S> due() {
        Instant now = clock.instant();
        return removeWhere(held -> held.retireAt != null && !held.retireAt.isAfter(now));
    }

    private List<S> removeWhere(Predicate<Held<S>> retired) {
        List<S> removed = new ArrayList<>();
        for (Iterator<Held<S>> iterator = byInstance.values().iterator(); iterator.hasNext(); ) {
            Held<S> held = iterator.next();
            if (retired.test(held)) {
                iterator.remove();
                removed.add(held.source);
            }
        }
        return removed;
    }

    private static final class Held<S> {
        private final CoreIdentity core;
        private final S source;
        private String connectionId;
        private @Nullable Instant retireAt;

        private Held(CoreIdentity core, S source, String connectionId) {
            this.core = core;
            this.source = source;
            this.connectionId = connectionId;
        }

        private void takenBy(String newConnectionId) {
            connectionId = newConnectionId;
            retireAt = null;
        }
    }
}
