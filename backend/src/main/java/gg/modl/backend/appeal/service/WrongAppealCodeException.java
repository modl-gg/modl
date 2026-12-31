package gg.modl.backend.appeal.service;

import gg.modl.backend.infrastructure.exception.ValidationException;

public class WrongAppealCodeException extends ValidationException {
    public static final String MACHINE_CODE = "APPEAL_CODE_WRONG";

    private static final String MESSAGE = "The appeal code is wrong.";

    public WrongAppealCodeException() {
        super(MESSAGE, MACHINE_CODE);
    }
}
