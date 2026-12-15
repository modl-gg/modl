package gg.modl.backend.maintenance;

import gg.modl.backend.infrastructure.exception.ConflictException;

public record MaintenanceConflict(MaintenanceKind starting, MaintenanceKind running, String code, String message) {
    public ConflictException refusal() {
        return new ConflictException(message, code);
    }
}
