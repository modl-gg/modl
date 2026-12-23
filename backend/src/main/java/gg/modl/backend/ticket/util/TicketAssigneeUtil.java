package gg.modl.backend.ticket.util;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.staff.data.StaffNameKey;
import org.jspecify.annotations.Nullable;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class TicketAssigneeUtil {
    public static final int MAX_ASSIGNEES = 20;
    public static final String TOO_MANY_ASSIGNEES = "TICKET_TOO_MANY_ASSIGNEES";
    private static final String UNASSIGNED = "none";

    private TicketAssigneeUtil() {
    }

    public static List<String> normalizeCsv(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }

        return normalizeCollection(Arrays.asList(value.split(",")));
    }

    public static List<String> normalizeAssignment(String value) {
        return UNASSIGNED.equalsIgnoreCase(value) ? List.of() : normalizeCsv(value);
    }

    public static List<String> normalizeCollection(@Nullable Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }

        Set<String> normalized = new LinkedHashSet<>();
        for (String value : values) {
            String token = normalizeSingle(value);
            if (token == null) {
                continue;
            }
            normalized.add(token);
        }
        if (normalized.size() > MAX_ASSIGNEES) {
            throw new ValidationException("A ticket can have at most " + MAX_ASSIGNEES + " assignees", TOO_MANY_ASSIGNEES);
        }

        if (normalized.isEmpty()) {
            return List.of();
        }

        return List.copyOf(normalized);
    }

    @Nullable
    public static String normalizeSingle(@Nullable String value) {
        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        return StaffNameKey.of(trimmed);
    }

    public static String toDisplayString(@Nullable List<String> assignedTo) {
        if (assignedTo == null || assignedTo.isEmpty()) {
            return "";
        }
        return String.join(", ", assignedTo);
    }
}
