package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.startup.StartRefusedException;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageWriteTarget;
import gg.modl.backend.storage.service.StorageOwnerMarker.Verdict;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class ConfiguredStorageOwnership implements SmartInitializingSingleton {
    static final String REFUSAL_PREFIX = "the storage set by MODL_STORAGE cannot be used: ";

    private final StorageProperties environment;
    private final StorageWriteTarget storage;
    private final StorageOwnerMarker marker;
    private final OperatorNotice notice;

    @Override
    public void afterSingletonsInstantiated() {
        if (environment.configuredType().isEmpty()) {
            return;
        }
        Verdict verdict;
        try {
            verdict = marker.inspect(storage.writeTarget());
        } catch (RuntimeException e) {
            log.warn("Could not check which modl installation owns the storage set by MODL_STORAGE; it is checked again once"
                + " modl has started", e);
            return;
        }
        if (verdict.isOwned() || verdict.isUnclaimed()) {
            return;
        }
        String reason = REFUSAL_PREFIX + verdict.requireRefusalReason();
        notice.publish("modl cannot start: {}.", reason);
        throw new StartRefusedException(reason);
    }
}
