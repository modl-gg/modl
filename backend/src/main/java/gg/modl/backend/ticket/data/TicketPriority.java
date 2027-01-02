package gg.modl.backend.ticket.data;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import gg.modl.backend.ticket.assignment.CanonicalAliasIndex;
import org.jspecify.annotations.Nullable;
import java.util.Optional;

public enum TicketPriority {
    LOW("low"),
    NORMAL("normal"),
    HIGH("high");

    private final String id;
    private static final CanonicalAliasIndex<TicketPriority> INDEX = CanonicalAliasIndex
        .of("ticket priority", values(), TicketPriority::getId)
        .alias(LOW, "minor")
        .alias(NORMAL, "medium")
        .alias(NORMAL, "default")
        .alias(NORMAL, "standard")
        .alias(HIGH, "urgent")
        .alias(HIGH, "critical")
        .alias(HIGH, "highest");

    TicketPriority(String id) {
        this.id = id;
    }

    public static TicketPriority resolveOrDefault(@Nullable String priority) {
        return priority == null || priority.isBlank() ? NORMAL : fromRequest(priority);
    }

    public static Optional<TicketPriority> find(@Nullable String value) {
        return INDEX.find(value);
    }

    public static TicketPriority fromRequest(@Nullable String value) {
        return INDEX.requireRequested(value);
    }

    public static TicketPriority fromStored(String value) {
        return INDEX.require(value);
    }

    @JsonCreator
    public static TicketPriority fromValue(String value) {
        return fromRequest(value);
    }

    @JsonValue
    public String getId() {
        return id;
    }
}
