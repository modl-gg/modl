package gg.modl.backend.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.storage.repository.StorageFileRepository;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ConfirmedStorageTotalTest {
    private final StorageFileRepository files = mock(StorageFileRepository.class);
    private final ConfirmedStorageTotal total = new ConfirmedStorageTotal(files);

    @Test
    void aDeltaThatArrivesDuringTheFirstLoadIsNotLost() {
        AtomicInteger calls = new AtomicInteger();
        when(files.sumTotalSize()).thenAnswer(invocation -> {
            if (calls.incrementAndGet() == 1) {
                total.added(50);
                return 100L;
            }
            return 150L;
        });

        assertThat(total.bytes()).isEqualTo(150L);
        total.added(10);
        assertThat(total.bytes()).isEqualTo(160L);
        verify(files, times(2)).sumTotalSize();
    }

    @Test
    void aDeltaThatArrivesDuringAResyncIsNotOverwritten() {
        AtomicInteger calls = new AtomicInteger();
        when(files.sumTotalSize()).thenAnswer(invocation -> switch (calls.incrementAndGet()) {
            case 1 -> 100L;
            case 2 -> {
                total.added(20);
                yield 100L;
            }
            default -> 120L;
        });
        assertThat(total.bytes()).isEqualTo(100L);

        total.resync();

        assertThat(total.bytes()).isEqualTo(120L);
        verify(files, times(3)).sumTotalSize();
    }

    @Test
    void aLoadThatKeepsRacingIsRetriedOnceOnTheNextRead() {
        AtomicInteger calls = new AtomicInteger();
        when(files.sumTotalSize()).thenAnswer(invocation -> {
            if (calls.incrementAndGet() <= 3) {
                total.added(5);
                return 100L;
            }
            return 115L;
        });

        assertThat(total.bytes()).isEqualTo(100L);
        assertThat(total.bytes()).isEqualTo(115L);
        assertThat(total.bytes()).isEqualTo(115L);
        verify(files, times(4)).sumTotalSize();
    }

    @Test
    void removalsNeverTakeTheTotalBelowZero() {
        when(files.sumTotalSize()).thenReturn(10L);
        assertThat(total.bytes()).isEqualTo(10L);

        total.removed(25);

        assertThat(total.bytes()).isZero();
    }
}
