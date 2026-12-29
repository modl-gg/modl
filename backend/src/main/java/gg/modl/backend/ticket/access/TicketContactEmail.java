package gg.modl.backend.ticket.access;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.ticket.content.TicketDataKeys;
import gg.modl.backend.ticket.data.Ticket;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class TicketContactEmail {
    private TicketContactEmail() {
    }

    @Nullable
    public static String stored(Ticket ticket) {
        Map<String, Object> data = ticket.getData();
        if (data == null) {
            return null;
        }
        return Stream.of(TicketDataKeys.CREATOR_EMAIL, TicketDataKeys.CONTACT_EMAIL)
            .map(key -> addressIn(data, key))
            .filter(address -> !address.isBlank())
            .findFirst()
            .orElse(null);
    }

    private static String addressIn(Map<String, Object> data, String key) {
        Object address = data.get(key);
        return address == null ? "" : address.toString();
    }

    @Nullable
    public static String deliverable(Ticket ticket) {
        return EmailAddressUtil.normalizeIfValid(stored(ticket));
    }
}
