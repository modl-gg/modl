package gg.modl.backend.ticket.access;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ContactEmailPolicy {
    private static final String EMAIL_FIELD = "email";
    private static final String INVALID_EMAIL = "INVALID_EMAIL";

    private final EmailCapability emailCapability;

    public enum Requirement {
        REQUIRED,
        OPTIONAL,
        NOT_ASKED;

        public Requirement optional() {
            return this == REQUIRED ? OPTIONAL : this;
        }
    }

    public Requirement forTickets(TicketForm form, boolean emailAuth) {
        if (form.isRequireEmail() || (emailAuth && emailCapability.isDeliveryEnabled())) {
            return Requirement.REQUIRED;
        }
        return asksForEmail(form) ? Requirement.OPTIONAL : Requirement.NOT_ASKED;
    }

    public boolean opensWithEmailCodes(TicketForm form, boolean optedIn) {
        return form.isRequireEmailAuth() || (optedIn && emailCapability.isDeliveryEnabled() && asksForEmail(form));
    }

    private boolean asksForEmail(TicketForm form) {
        return form.isRequireEmail()
            || (emailCapability.isDeliveryEnabled() && !Boolean.FALSE.equals(form.getAllowEmailNotifications()));
    }

    public Requirement forAppeals() {
        return emailCapability.isDeliveryEnabled() ? Requirement.REQUIRED : Requirement.NOT_ASKED;
    }

    @Nullable
    public String accept(@Nullable String email, Requirement requirement) {
        if (requirement == Requirement.NOT_ASKED) {
            return null;
        }
        String normalized = EmailAddressUtil.normalize(email);
        if (normalized == null) {
            if (requirement == Requirement.REQUIRED) {
                throw refusal("An email address is required");
            }
            return null;
        }
        if (!EmailAddressUtil.isValid(normalized)) {
            throw refusal("A valid email address is required");
        }
        return normalized;
    }

    private static FieldValidationException refusal(String message) {
        return new FieldValidationException(List.of(new FieldProblem(EMAIL_FIELD, message, INVALID_EMAIL)));
    }
}
