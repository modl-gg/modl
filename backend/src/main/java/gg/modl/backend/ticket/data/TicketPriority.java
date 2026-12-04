package gg.modl.backend.ticket.data;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import gg.modl.backend.infrastructure.util.CanonicalAliasIndex;
import org.jspecify.annotations.Nullable;
import java.util.Optional;

public enum TicketPriority {
    LOW("low", "Low"),
    NORMAL("normal", "Normal"),
    HIGH("high", "High");

    private final String id;
    private final String displayName;
    private static final CanonicalAliasIndex<TicketPriority> INDEX = CanonicalAliasIndex
        .of("ticket priority", values(), TicketPriority::getId)
        .alias(LOW, "minor")
        .alias(NORMAL, "medium")
        .alias(NORMAL, "default")
        .alias(NORMAL, "standard")
        .alias(HIGH, "urgent")
        .alias(HIGH, "critical")
        .alias(HIGH, "highest");

    TicketPriority(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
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

    public String getDisplayName() {
        return displayName;
    }
}
