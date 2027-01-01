package gg.modl.backend.ticket.data;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import org.jspecify.annotations.Nullable;

public record TicketAuthor(String name, @Nullable String staffId) {
    public static TicketAuthor of(PunishmentIssuer issuer) {
        return new TicketAuthor(issuer.name(), issuer.kind() == PunishmentIssuerKind.STAFF ? issuer.id() : null);
    }

    public static TicketAuthor automated(String name) {
        return new TicketAuthor(name, null);
    }
}
