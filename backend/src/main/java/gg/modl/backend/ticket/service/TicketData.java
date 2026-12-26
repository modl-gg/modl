package gg.modl.backend.ticket.service;

import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class TicketData {
    private TicketData() {
    }

    static Map<String, Object> merged(@Nullable Map<String, Object> existing, Map<String, Object> changes) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (existing != null) {
            merged.putAll(existing);
        }
        merged.putAll(changes);
        return merged;
    }
}
