package gg.modl.backend.serverkey.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.ServerKeyChangedEvent;
import gg.modl.backend.serverkey.ServerKeyRevokedEvent;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.serverkey.repository.ServerKeyRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class ServerKeyCacheTest {
    private static final ServerKey KEY =
        new ServerKey("k1", "lobby", ServerKeyScope.BEHIND_PROXY, false, "h".repeat(64), "abcdefgh", null, Instant.EPOCH, null);

    private final ServerKeyRepository repository = mock(ServerKeyRepository.class);
    private final AtomicLong nanos = new AtomicLong();
    private final ServerKeyCache cache = new ServerKeyCache(repository, nanos::get);

    @Test
    void lookupsAreServedFromTheCacheUntilTheKeyChanges() {
        ServerKey changed = KEY.withAllowProxyCommands(true);
        when(repository.findAll()).thenReturn(List.of(KEY)).thenReturn(List.of(changed));

        assertThat(cache.findByHash(KEY.keyHash())).contains(KEY);
        assertThat(cache.findById(KEY.id())).contains(KEY);
        verify(repository, times(1)).findAll();

        cache.onChanged(new ServerKeyChangedEvent(changed));
        assertThat(cache.findByHash(KEY.keyHash())).contains(changed);
        verify(repository, times(2)).findAll();
    }

    @Test
    void aRevokedKeyIsGoneAtOnce() {
        when(repository.findAll()).thenReturn(List.of(KEY)).thenReturn(List.of());

        assertThat(cache.findById("k1")).contains(KEY);
        cache.onRevoked(new ServerKeyRevokedEvent(KEY));

        assertThat(cache.findById("k1")).isEmpty();
        assertThat(cache.findByHash(KEY.keyHash())).isEmpty();
    }

    @Test
    void madeUpKeysNeverReachTheDatabase() {
        when(repository.findAll()).thenReturn(List.of(KEY));

        for (int attempt = 0; attempt < 1_000; attempt++) {
            assertThat(cache.findByHash("made up " + attempt)).isEmpty();
        }

        verify(repository, times(1)).findAll();
        verifyNoMoreInteractions(repository);
    }

    @Test
    void theKeysAreReadAgainAfterAWhile() {
        when(repository.findAll()).thenReturn(List.of()).thenReturn(List.of(KEY));

        assertThat(cache.findById("k1")).isEmpty();
        nanos.addAndGet(ServerKeyCache.LIFETIME.toNanos());

        assertThat(cache.findById("k1")).contains(KEY);
    }

    @Test
    void aFailedReadIsNotRemembered() {
        when(repository.findAll()).thenThrow(new DatabaseBusyException("busy", Duration.ofSeconds(1))).thenReturn(List.of(KEY));

        assertThatThrownBy(() -> cache.findById("k1")).isInstanceOf(DatabaseBusyException.class);

        assertThat(cache.findById("k1")).contains(KEY);
    }
}
