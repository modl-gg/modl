package gg.modl.backend.serverkey.service;

import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.ServerKeyChangedEvent;
import gg.modl.backend.serverkey.ServerKeyRevokedEvent;
import gg.modl.backend.serverkey.repository.ServerKeyRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
public class ServerKeyCache {
    static final Duration LIFETIME = Duration.ofSeconds(30);

    private final ServerKeyRepository repository;
    private final LongSupplier nanoClock;
    private final AtomicReference<@Nullable Loading> loading = new AtomicReference<>();

    @Autowired
    public ServerKeyCache(ServerKeyRepository repository) {
        this(repository, System::nanoTime);
    }

    ServerKeyCache(ServerKeyRepository repository, LongSupplier nanoClock) {
        this.repository = repository;
        this.nanoClock = nanoClock;
    }

    public Optional<ServerKey> findByHash(String keyHash) {
        return Optional.ofNullable(keys().byHash().get(keyHash));
    }

    public Optional<ServerKey> findById(String keyId) {
        return Optional.ofNullable(keys().byId().get(keyId));
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void onChanged(ServerKeyChangedEvent event) {
        loading.set(null);
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void onRevoked(ServerKeyRevokedEvent event) {
        loading.set(null);
    }

    private Keys keys() {
        while (true) {
            Loading known = loading.get();
            if (known != null && nanoClock.getAsLong() - known.startedAt() < LIFETIME.toNanos()) {
                return known.await();
            }
            Loading own = new Loading(new CompletableFuture<>(), nanoClock.getAsLong());
            if (loading.compareAndSet(known, own)) {
                return load(own);
            }
        }
    }

    private Keys load(Loading own) {
        try {
            Keys keys = Keys.of(repository.findAll());
            own.keys().complete(keys);
            return keys;
        } catch (RuntimeException | Error failed) {
            loading.compareAndSet(own, null);
            own.keys().completeExceptionally(failed);
            throw failed;
        }
    }

    private record Loading(CompletableFuture<Keys> keys, long startedAt) {
        private Keys await() {
            try {
                return keys.join();
            } catch (CompletionException failed) {
                if (failed.getCause() instanceof RuntimeException cause) {
                    throw cause;
                }
                throw failed;
            }
        }
    }

    private record Keys(Map<String, ServerKey> byHash, Map<String, ServerKey> byId) {
        private static Keys of(List<ServerKey> all) {
            return new Keys(indexed(all, ServerKey::keyHash), indexed(all, ServerKey::id));
        }

        private static Map<String, ServerKey> indexed(List<ServerKey> all, Function<ServerKey, String> key) {
            return all.stream().collect(Collectors.toUnmodifiableMap(key, Function.identity()));
        }
    }
}
