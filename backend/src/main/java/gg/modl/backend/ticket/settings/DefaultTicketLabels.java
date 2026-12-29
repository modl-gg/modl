package gg.modl.backend.ticket.settings;

import java.util.List;
import java.util.UUID;

public final class DefaultTicketLabels {
    private DefaultTicketLabels() {
    }

    public static TicketLabelSettings create() {
        return TicketLabelSettings.builder()
            .labels(List.of(
                label("high priority", "#e74c3c", "High priority tickets"),
                label("needs admin review", "#f39c12", "Tickets that need review"),
                label("in progress", "#2ecc71", "Tickets being worked on"),
                label("won't fix", "#6b7280", "Issues that won't be fixed"),
                label("duplicate", "#6b7280", "Duplicate tickets")))
            .build();
    }

    private static Label label(String name, String color, String description) {
        return Label.builder().id(UUID.randomUUID().toString()).name(name).color(color).description(description).build();
    }
}
