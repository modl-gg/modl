package gg.modl.backend.appeal.service;

import gg.modl.backend.infrastructure.exception.ValidationException;

public class PunishmentNotActiveException extends ValidationException {
    public static final String MACHINE_CODE = "PUNISHMENT_NOT_ACTIVE";

    private static final String MESSAGE = "This punishment is no longer active and cannot be appealed.";

    public PunishmentNotActiveException() {
        super(MESSAGE, MACHINE_CODE);
    }
}
