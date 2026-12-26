package gg.modl.backend.player.data.punishment;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;

public record PunishmentOperationResult(
    PunishmentOperationStatus status,
    String message,
    boolean success,
    int affectedCount
) {
    public static final String ENDED_CODE = "PUNISHMENT_ENDED";
    private static final String ENDED_MESSAGE = "This punishment has already ended";

    public static PunishmentOperationResult success(String message, int affectedCount) {
        return new PunishmentOperationResult(PunishmentOperationStatus.SUCCESS, message, true, affectedCount);
    }

    public static PunishmentOperationResult notFound(String message) {
        return new PunishmentOperationResult(PunishmentOperationStatus.NOT_FOUND, message, false, 0);
    }

    public static PunishmentOperationResult noOp(String message) {
        return new PunishmentOperationResult(PunishmentOperationStatus.NO_OP, message, false, 0);
    }

    public static PunishmentOperationResult ended() {
        return new PunishmentOperationResult(PunishmentOperationStatus.ENDED, ENDED_MESSAGE, false, 0);
    }

    public PunishmentOperationResult requireFound() {
        if (status == PunishmentOperationStatus.NOT_FOUND) {
            throw new ResourceNotFoundException(message);
        }
        return this;
    }

    public PunishmentOperationResult requireApplicable() {
        return switch (requireFound().status) {
            case INVALID_REQUEST -> throw new ValidationException(message);
            case ENDED -> throw new ConflictException(message, ENDED_CODE);
            case SUCCESS, NOT_FOUND, NO_OP -> this;
        };
    }
}
