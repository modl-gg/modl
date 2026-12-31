package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.ticket.data.TicketCategory;

public final class TicketCategories {
    static final String APPEAL_NEEDS_PUNISHMENT = "APPEAL_NEEDS_PUNISHMENT";
    static final String REPORT_NEEDS_GAME = "REPORT_NEEDS_GAME";

    private TicketCategories() {
    }

    public static void requireOpenableAsTicket(TicketCategory category) {
        if (category == TicketCategory.APPEAL) {
            throw new ValidationException("Appeals are opened from the appeal page of a punishment", APPEAL_NEEDS_PUNISHMENT);
        }
    }

    static void requireOpenableOnTheWebsite(TicketCategory category) {
        requireOpenableAsTicket(category);
        if (category.isReport()) {
            throw new ValidationException("Players and chat are reported in game", REPORT_NEEDS_GAME);
        }
    }
}
