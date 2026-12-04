package gg.modl.backend.storage.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import gg.modl.backend.support.MutableClock;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageBackendsTest {
    private static final StorageProperties.S3 FIRST = new StorageProperties.S3("https://s3.invalid", "eu-1", "modl", "AKID",
        "secret", null);
    private static final StorageProperties.S3 ROTATED = FIRST.withSecretKey("rotated");

    @TempDir
    Path storageRoot;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final List<S3ObjectStorage> created = new ArrayList<>();
    private LocalObjectStorage local;
    private StorageBackends backends;

    @BeforeEach
    void setUp() {
        local = StorageTestBackends.local(storageRoot);
        backends = new StorageBackends(local, clock, settings -> {
            S3ObjectStorage client = mock(S3ObjectStorage.class);
            created.add(client);
            return client;
        });
    }

    @Test
    void aRetiredClientStaysOpenUntilTheGracePasses() {
        S3ObjectStorage first = (S3ObjectStorage) backends.backend(StorageType.S3, FIRST);
        ObjectStorage rotated = backends.backend(StorageType.S3, ROTATED);

        backends.retireUnused(new StorageRoute.Stable(StorageType.S3, rotated));
        clock.advance(StorageBackends.RETIRED_CLIENT_GRACE.minus(Duration.ofSeconds(1)));
        backends.closeExpiredRetirements();

        verify(first, never()).close();

        clock.advance(Duration.ofSeconds(1));
        backends.closeExpiredRetirements();

        verify(first).close();
    }

    @Test
    void retiringAgainClosesClientsWhoseGraceHasPassed() {
        S3ObjectStorage first = (S3ObjectStorage) backends.backend(StorageType.S3, FIRST);
        ObjectStorage rotated = backends.backend(StorageType.S3, ROTATED);
        StorageRoute route = new StorageRoute.Stable(StorageType.S3, rotated);

        backends.retireUnused(route);
        clock.advance(StorageBackends.RETIRED_CLIENT_GRACE);
        backends.retireUnused(route);

        verify(first).close();
    }

    @Test
    void aRetiredClientAskedForAgainWithinTheGraceIsReused() {
        ObjectStorage first = backends.backend(StorageType.S3, FIRST);

        backends.retireUnused(new StorageRoute.Stable(StorageType.LOCAL, local));
        ObjectStorage again = backends.backend(StorageType.S3, FIRST);
        clock.advance(StorageBackends.RETIRED_CLIENT_GRACE);
        backends.closeExpiredRetirements();

        assertThat(again).isSameAs(first);
        assertThat(created).hasSize(1);
        verify((S3ObjectStorage) first, never()).close();
    }

    @Test
    void closingClosesRetiredClientsToo() {
        S3ObjectStorage first = (S3ObjectStorage) backends.backend(StorageType.S3, FIRST);
        S3ObjectStorage rotated = (S3ObjectStorage) backends.backend(StorageType.S3, ROTATED);
        backends.retireUnused(new StorageRoute.Stable(StorageType.S3, rotated));

        backends.close();

        verify(first).close();
        verify(rotated).close();
    }
}
