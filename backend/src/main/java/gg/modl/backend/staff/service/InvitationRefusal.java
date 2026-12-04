package gg.modl.backend.staff.service;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import java.util.Collection;
import java.util.List;
import org.springframework.http.HttpStatus;

public record InvitationRefusal(HttpStatus status, String code, String message) {
    public static final InvitationRefusal INVALID_EMAIL = new InvitationRefusal(
        HttpStatus.BAD_REQUEST, "STAFF_INVITE_EMAIL_INVALID", "A valid email address is required.");
    public static final InvitationRefusal OWNER_EMAIL = new InvitationRefusal(
        HttpStatus.CONFLICT, "STAFF_INVITE_OWNER_EMAIL", "Cannot send invitation to the admin email address.");
    public static final InvitationRefusal ALREADY_STAFF = new InvitationRefusal(
        HttpStatus.CONFLICT, "STAFF_INVITE_ALREADY_STAFF", "Email is already associated with an existing user.");
    public static final InvitationRefusal ALREADY_PENDING = new InvitationRefusal(
        HttpStatus.CONFLICT, "STAFF_INVITE_PENDING", "An invitation for this email is already pending.");
    public static final InvitationRefusal NOT_DELIVERED = new InvitationRefusal(
        HttpStatus.BAD_GATEWAY, "STAFF_INVITE_NOT_DELIVERED", "Failed to send invitation email.");
    public static final InvitationRefusal NONE_SENT = new InvitationRefusal(
        HttpStatus.BAD_REQUEST, "STAFF_INVITE_NONE_SENT", "No invitations were sent.");

    public static InvitationRefusal of(BaseApplicationException refused) {
        return new InvitationRefusal(refused.getStatus(), refused.getMachineCode(), refused.userMessage());
    }

    public static InvitationRefusal common(Collection<InvitationRefusal> refusals) {
        List<InvitationRefusal> distinct = refusals.stream().distinct().toList();
        return distinct.size() == 1 ? distinct.getFirst() : NONE_SENT;
    }

    public InvitationRefusedException toException() {
        return new InvitationRefusedException(this);
    }
}
