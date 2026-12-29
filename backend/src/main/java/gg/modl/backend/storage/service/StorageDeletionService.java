package gg.modl.backend.storage.service;

import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.UploadOrigin;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.storage.repository.StorageReservation;
import gg.modl.backend.storage.repository.StorageReservationRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class StorageDeletionService {
    static final Duration MIN_SETTLE_RETRY = Duration.ofMinutes(10);
    static final Duration MAX_SETTLE_RETRY = Duration.ofDays(1);

    private final StorageFileRepository storageFileRepository;
    private final StorageReservationRepository reservationRepository;
    private final ObjectStorage objectStorage;
    private final ConfirmedStorageTotal confirmedStorageTotal;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final List<StoredObjectDeletionListener> deletionListeners;

    public void delete(Server server, Collection<String> keys) {
        unitOfWork.write(() -> deleteWithUnit(server, keys));
    }

    public void deleteWithUnit(Server server, Collection<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        UnitFrame.requireWrite();
        Map<String, Long> bytesByKey = removeRecords(keys);
        unitOfWork.afterCommit(() -> deleteObjects(server, bytesByKey));
    }

    int deleteUnattachedExpired(Server server, Instant now, Instant uploadedSince, int limit) {
        return unitOfWork.write(() -> {
            List<String> expired = storageFileRepository.findUnattachedExpired(now, uploadedSince, limit);
            deleteWithUnit(server, expired);
            return expired.size();
        });
    }

    public void discard(Server server, String key) {
        if (unitOfWork.read(() -> storageFileRepository.findByKey(key).isPresent())) {
            return;
        }
        if (!objectStorage.delete(key)) {
            log.warn("Failed to delete discarded upload key={}", key);
            return;
        }
        reservationRepository.release(List.of(key));
    }

    public SettleOutcome settle(Server server, String key) {
        Optional<StorageReservation> abandoned = unitOfWork.write(() -> reservationRepository.claim(key)
            .filter(claimed -> storageFileRepository.findByKey(key).isEmpty()));
        if (abandoned.isEmpty()) {
            return SettleOutcome.CONFIRMED;
        }
        if (!objectStorage.delete(key)) {
            reservationRepository.reserve(abandoned.get().retryAt(nextSettleAttempt(abandoned.get())));
            return SettleOutcome.RETAINED;
        }
        notifyDeleted(server, List.of(key));
        return SettleOutcome.ABANDONED;
    }

    private Instant nextSettleAttempt(StorageReservation reservation) {
        Instant now = clock.instant();
        Duration age = Duration.between(reservation.createdAt(), now);
        Duration delay = age.compareTo(MIN_SETTLE_RETRY) < 0 ? MIN_SETTLE_RETRY
            : age.compareTo(MAX_SETTLE_RETRY) > 0 ? MAX_SETTLE_RETRY : age;
        return now.plus(delay);
    }

    private Map<String, Long> removeRecords(Collection<String> keys) {
        Map<String, Long> bytesByKey = new LinkedHashMap<>();
        keys.forEach(key -> bytesByKey.put(key, 0L));
        storageFileRepository.findByKeys(keys).forEach(file -> bytesByKey.put(file.key(), file.size()));
        storageFileRepository.deleteByKeys(keys);
        reservationRepository.release(keys);
        long freedBytes = bytesByKey.values().stream().mapToLong(Long::longValue).sum();
        unitOfWork.afterCommit(() -> confirmedStorageTotal.removed(freedBytes));
        return bytesByKey;
    }

    private void deleteObjects(Server server, Map<String, Long> bytesByKey) {
        List<String> keys = List.copyOf(bytesByKey.keySet());
        Set<String> undeleted = objectStorage.deleteAll(keys);
        if (!undeleted.isEmpty()) {
            log.warn("{} stored object(s) could not be deleted and will be reclaimed later", undeleted.size());
            retryLater(bytesByKey, undeleted);
        }
        List<String> deleted = keys.stream().filter(key -> !undeleted.contains(key)).toList();
        if (!deleted.isEmpty()) {
            notifyDeleted(server, deleted);
        }
    }

    private void retryLater(Map<String, Long> bytesByKey, Set<String> undeleted) {
        try {
            unitOfWork.write(() -> {
                Instant now = clock.instant();
                Set<String> reserved = reservationRepository.findReservedKeys(undeleted);
                undeleted.stream()
                    .filter(key -> !reserved.contains(key))
                    .map(key -> new StorageReservation(key, bytesByKey.getOrDefault(key, 0L), true, now.plus(MIN_SETTLE_RETRY), now,
                        UploadOrigin.AUTHENTICATED))
                    .forEach(reservationRepository::reserve);
            });
        } catch (RuntimeException e) {
            log.warn("The retry of {} failed deletion(s) could not be recorded; the nightly cleanup deletes them", undeleted.size(), e);
        }
    }

    void notifyDeleted(Server server, Collection<String> keys) {
        for (StoredObjectDeletionListener listener : deletionListeners) {
            try {
                listener.onStoredObjectsDeleted(server, keys);
            } catch (RuntimeException e) {
                log.warn("A storage deletion listener failed for {} key(s)", keys.size(), e);
            }
        }
    }

    public enum SettleOutcome {
        CONFIRMED,
        ABANDONED,
        RETAINED
    }
}
