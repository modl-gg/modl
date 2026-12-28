package gg.modl.backend.update.rollout;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceLease;
import gg.modl.backend.maintenance.MaintenanceOperations;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class RolloutLease {
    private final MaintenanceOperations maintenance;
    private @Nullable MaintenanceLease held;

    synchronized void take() {
        if (held == null) {
            held = maintenance.acquire(MaintenanceKind.SERVER_ROLLOUT);
        }
    }

    synchronized boolean tryTake() {
        try {
            take();
            return true;
        } catch (ConflictException e) {
            log.debug("The update of the Minecraft servers waits: {}", e.getMessage());
            return false;
        }
    }

    @PreDestroy
    synchronized void release() {
        MaintenanceLease lease = held;
        held = null;
        if (lease != null) {
            lease.close();
        }
    }
}
