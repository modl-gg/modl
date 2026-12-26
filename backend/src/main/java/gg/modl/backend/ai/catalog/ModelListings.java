package gg.modl.backend.ai.catalog;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.model.AiModelListing;
import gg.modl.backend.infrastructure.util.Caches;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

final class ModelListings {
    private static final int CAPACITY = 32;
    private static final Duration RETENTION = Duration.ofDays(7);
    private static final Duration FRESHNESS = Duration.ofHours(6);
    private static final Set<AiFailureKind> NEVER_STALE = Set.of(AiFailureKind.AUTH, AiFailureKind.PERMISSION);
    private static final Comparator<AiModelInfo> BY_ID = Comparator.comparing(model -> model.id().toLowerCase(Locale.ROOT));

    private final Clock clock;
    private final Cache<String, Listed> listings = Caches.newBuilder()
        .maximumSize(CAPACITY)
        .expireAfterWrite(RETENTION)
        .build();
    private final ConcurrentMap<String, CompletableFuture<AiModelCatalog>> inFlight = new ConcurrentHashMap<>();

    ModelListings(Clock clock) {
        this.clock = clock;
    }

    AiModelCatalog list(String fingerprint, boolean refresh, Supplier<AiModelListing> fetch) {
        Listed cached = listings.getIfPresent(fingerprint);
        if (!refresh && cached != null && cached.fetchedAt().plus(FRESHNESS).isAfter(clock.instant())) {
            return cached.toCatalog(false, null);
        }
        CompletableFuture<AiModelCatalog> mine = new CompletableFuture<>();
        CompletableFuture<AiModelCatalog> running = inFlight.putIfAbsent(fingerprint, mine);
        if (running != null) {
            return running.join();
        }
        try {
            AiModelCatalog fetched = stored(fingerprint, fetch.get());
            mine.complete(fetched);
            return fetched;
        } catch (RuntimeException failure) {
            mine.completeExceptionally(failure);
            throw failure;
        } finally {
            inFlight.remove(fingerprint, mine);
        }
    }

    Optional<AiModelCatalog> cached(String fingerprint) {
        return Optional.ofNullable(listings.getIfPresent(fingerprint)).map(listed -> listed.toCatalog(false, null));
    }

    private AiModelCatalog stored(String fingerprint, AiModelListing listing) {
        AiFailureKind failure = listing.failure();
        if (failure != null) {
            Listed previous = listings.getIfPresent(fingerprint);
            if (previous == null || NEVER_STALE.contains(failure)) {
                return AiModelCatalog.failed(failure);
            }
            return previous.toCatalog(true, failure);
        }
        Listed fresh = new Listed(listing.models().stream().sorted(BY_ID).toList(), clock.instant(), listing.complete());
        listings.put(fingerprint, fresh);
        return fresh.toCatalog(false, null);
    }

    private record Listed(List<AiModelInfo> models, Instant fetchedAt, boolean complete) {
        AiModelCatalog toCatalog(boolean stale, @Nullable AiFailureKind failure) {
            return new AiModelCatalog(models, stale, fetchedAt, failure, complete && !stale);
        }
    }
}
