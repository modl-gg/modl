package gg.modl.backend.ticket.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.ticket.access.ContactEmailPolicy.Requirement;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import org.junit.jupiter.api.Test;

class ContactEmailPolicyTest {

    @Test
    void appealsAskForAnEmailOnlyWhenDeliveryIsEnabled() {
        assertEquals(Requirement.REQUIRED, new ContactEmailPolicy(() -> true).forAppeals());
        assertEquals(Requirement.NOT_ASKED, new ContactEmailPolicy(() -> false).forAppeals());
    }

    @Test
    void ticketsRequireAnEmailWhenTheirFormDoesOrWhenCodesAreMailedToIt() {
        ContactEmailPolicy delivering = new ContactEmailPolicy(() -> true);
        ContactEmailPolicy silent = new ContactEmailPolicy(() -> false);
        TicketForm optional = new TicketForm();
        TicketForm required = TicketForm.builder().requireEmail(true).build();

        assertEquals(Requirement.OPTIONAL, delivering.forTickets(optional, false));
        assertEquals(Requirement.REQUIRED, delivering.forTickets(optional, true));
        assertEquals(Requirement.NOT_ASKED, silent.forTickets(optional, true));
        assertEquals(Requirement.REQUIRED, silent.forTickets(required, false));
    }

    @Test
    void anAddressTheFormNeverAskedForIsDropped() {
        ContactEmailPolicy policy = new ContactEmailPolicy(() -> true);

        assertNull(policy.accept("player@example.com", Requirement.NOT_ASKED));
        assertNull(policy.accept("not-an-email", Requirement.NOT_ASKED.optional()));
    }

    @Test
    void acceptsAndNormalizesValidEmails() {
        ContactEmailPolicy policy = new ContactEmailPolicy(() -> true);

        assertEquals("player@example.com", policy.accept("  Player@Example.COM ", Requirement.REQUIRED));
    }

    @Test
    void blankEmailsAreAbsentUnlessRequired() {
        ContactEmailPolicy policy = new ContactEmailPolicy(() -> false);

        assertNull(policy.accept("   ", Requirement.OPTIONAL));
        assertNull(policy.accept(null, Requirement.OPTIONAL));
        assertThrows(ValidationException.class, () -> policy.accept("", Requirement.REQUIRED));
    }

    @Test
    void invalidEmailsAreRejectedEvenWhenOptional() {
        ContactEmailPolicy policy = new ContactEmailPolicy(() -> false);

        assertThrows(ValidationException.class, () -> policy.accept("not-an-email", Requirement.OPTIONAL));
    }
}
