package gg.modl.backend.staff.service;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import lombok.Getter;

@Getter
public class InvitationRefusedException extends BaseApplicationException {
    private final InvitationRefusal refusal;

    InvitationRefusedException(InvitationRefusal refusal) {
        super(refusal.message(), refusal.status(), refusal.code());
        this.refusal = refusal;
    }
}
