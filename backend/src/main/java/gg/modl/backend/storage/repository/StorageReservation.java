package gg.modl.backend.storage.repository;

import gg.modl.backend.storage.UploadOrigin;
import java.time.Instant;

public record StorageReservation(String key, long bytes, boolean landed, Instant settleAfter, Instant createdAt, UploadOrigin origin) {
    public StorageReservation replacedBy(String replacementKey, long replacementBytes) {
        return new StorageReservation(replacementKey, replacementBytes, false, settleAfter, createdAt, origin);
    }

    public StorageReservation retryAt(Instant nextSettleAfter) {
        return new StorageReservation(key, bytes, landed, nextSettleAfter, createdAt, origin);
    }
}
