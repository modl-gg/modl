package gg.modl.backend.ticket.form;

import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import org.jspecify.annotations.Nullable;

public record OfferedForm(TicketForm form, int shortestExplanation) {
    private static final int ANY_LENGTH = 1;

    public static OfferedForm ofTicket(@Nullable TicketForm form) {
        return new OfferedForm(form == null ? new TicketForm() : form, ANY_LENGTH);
    }
}
