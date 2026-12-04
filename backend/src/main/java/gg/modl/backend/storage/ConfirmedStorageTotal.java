package gg.modl.backend.storage;

import gg.modl.backend.storage.repository.StorageFileRepository;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ConfirmedStorageTotal {
    private static final int LOAD_ATTEMPTS = 3;

    private final StorageFileRepository storageFileRepository;
    private final AtomicReference<Total> total = new AtomicReference<>(Total.UNLOADED);
    private final ReentrantLock loadLock = new ReentrantLock();

    public long bytes() {
        Total known = total.get();
        if (known.current()) {
            return known.bytes();
        }
        loadLock.lock();
        try {
            Total latest = total.get();
            return latest.current() ? latest.bytes() : load(!latest.stale());
        } finally {
            loadLock.unlock();
        }
    }

    public void added(long size) {
        adjust(size);
    }

    public void removed(long size) {
        adjust(-size);
    }

    public void resync() {
        loadLock.lock();
        try {
            load(true);
        } finally {
            loadLock.unlock();
        }
    }

    private long load(boolean reloadWhenRaced) {
        long sum = 0L;
        for (int attempt = 0; attempt < LOAD_ATTEMPTS; attempt++) {
            Total before = total.get();
            sum = storageFileRepository.sumTotalSize();
            if (total.compareAndSet(before, Total.loaded(sum, false))) {
                return sum;
            }
        }
        total.set(Total.loaded(sum, reloadWhenRaced));
        return sum;
    }

    private void adjust(long delta) {
        total.updateAndGet(current -> current.adjustedBy(delta));
    }

    private record Total(long bytes, boolean loaded, boolean stale) {
        static final Total UNLOADED = new Total(0L, false, false);

        static Total loaded(long bytes, boolean stale) {
            return new Total(bytes, true, stale);
        }

        boolean current() {
            return loaded && !stale;
        }

        Total adjustedBy(long delta) {
            return new Total(loaded ? Math.max(0L, bytes + delta) : bytes, loaded, stale);
        }
    }
}
