package gg.modl.backend.storage.service;

import gg.modl.backend.storage.UnattachedUploadProperties;
import gg.modl.backend.storage.repository.StorageFileRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UploadAttachments {
    private final StorageFileRepository storageFileRepository;
    private final UnattachedUploadProperties properties;
    private final Clock clock;

    public int attach(Collection<String> keys) {
        return storageFileRepository.markAttached(keys);
    }

    public void release(Collection<String> keys) {
        storageFileRepository.expireUnattached(keys, expiryFrom(clock.instant()));
    }

    public Instant expiryFrom(Instant confirmedAt) {
        return confirmedAt.plus(properties.unattachedUploadTtl());
    }
}
