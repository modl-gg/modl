package gg.modl.backend.storage.backend;

import gg.modl.backend.maintenance.MaintenanceActivity;
import gg.modl.backend.maintenance.MaintenanceKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StorageMoveActivity implements MaintenanceActivity {
    private final SwitchableObjectStorage storage;
    private final OldCopyRemoval oldCopyRemoval;

    @Override
    public MaintenanceKind kind() {
        return MaintenanceKind.STORAGE_MOVE;
    }

    @Override
    public boolean isActive() {
        return storage.route() instanceof StorageRoute.Migrating || oldCopyRemoval.isRemovingOldCopies();
    }
}
