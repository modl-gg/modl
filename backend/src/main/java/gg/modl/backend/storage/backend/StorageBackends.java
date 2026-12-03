package gg.modl.backend.storage.backend;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import gg.modl.backend.storage.s3.S3StorageFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class StorageBackends implements AutoCloseable {
    static final Duration RETIRED_CLIENT_GRACE = Duration.ofMinutes(15);

    private final LocalObjectStorage local;
    private final Clock clock;
    private final Function<StorageProperties.S3, S3ObjectStorage> opener;
    private final Map<StorageProperties.S3, S3ObjectStorage> opened = new LinkedHashMap<>();
    private final Map<StorageProperties.S3, Retired> retired = new LinkedHashMap<>();

    StorageBackends(LocalObjectStorage local, Clock clock) {
        this(local, clock, connection -> S3StorageFactory.create(connection, clock));
    }

    StorageBackends(LocalObjectStorage local, Clock clock, Function<StorageProperties.S3, S3ObjectStorage> opener) {
        this.local = local;
        this.clock = clock;
        this.opener = opener;
    }

    synchronized ObjectStorage backend(StorageType kind, StorageProperties.S3 settings) {
        return switch (kind) {
            case LOCAL -> local;
            case S3 -> opened.computeIfAbsent(settings, this::reopen);
        };
    }

    ObjectStorage backend(StorageBackendAddress address) {
        return backend(address.kind(), address.connection());
    }

    synchronized void retireUnused(StorageRoute route) {
        closeExpiredRetirements();
        List<ObjectStorage> used = route.inUse();
        Instant now = clock.instant();
        Iterator<Map.Entry<StorageProperties.S3, S3ObjectStorage>> entries = opened.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<StorageProperties.S3, S3ObjectStorage> entry = entries.next();
            if (!used.contains(entry.getValue())) {
                retired.put(entry.getKey(), new Retired(entry.getValue(), now));
                entries.remove();
            }
        }
    }

    synchronized void closeExpiredRetirements() {
        Instant cutoff = clock.instant().minus(RETIRED_CLIENT_GRACE);
        retired.values().removeIf(client -> {
            if (client.retiredAt().isAfter(cutoff)) {
                return false;
            }
            close(client.storage());
            return true;
        });
    }

    @Override
    public synchronized void close() {
        opened.values().forEach(StorageBackends::close);
        opened.clear();
        retired.values().forEach(client -> close(client.storage()));
        retired.clear();
    }

    private S3ObjectStorage reopen(StorageProperties.S3 settings) {
        Retired kept = retired.remove(settings);
        return kept != null ? kept.storage() : opener.apply(settings);
    }

    private record Retired(S3ObjectStorage storage, Instant retiredAt) {
    }

    private static void close(S3ObjectStorage storage) {
        try {
            storage.close();
        } catch (RuntimeException e) {
            log.debug("Could not close an S3 client", e);
        }
    }
}
