package gg.modl.backend.storage.backend;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class RetiredStorageClients {
    private final StorageBackends backends;

    RetiredStorageClients(StorageBackends backends) {
        this.backends = backends;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1M")
    void closeExpired() {
        backends.closeExpiredRetirements();
    }
}
