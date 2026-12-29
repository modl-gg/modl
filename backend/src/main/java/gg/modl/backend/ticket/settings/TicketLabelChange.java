package gg.modl.backend.ticket.settings;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record TicketLabelChange(Map<String, String> renamed, Set<String> removed) {
    public TicketLabelChange {
        renamed = Map.copyOf(renamed);
        removed = Set.copyOf(removed);
    }

    public static TicketLabelChange between(List<Label> before, List<Label> after) {
        Map<String, String> namesById = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (Label label : after) {
            namesById.put(label.getId(), label.getName());
            names.add(label.getName());
        }
        Map<String, String> renamed = new HashMap<>();
        Set<String> removed = new HashSet<>();
        for (Label label : before) {
            String current = namesById.get(label.getId());
            if (current == null) {
                if (!names.contains(label.getName())) {
                    removed.add(label.getName());
                }
            } else if (!current.equals(label.getName())) {
                renamed.put(label.getName(), current);
            }
        }
        return new TicketLabelChange(renamed, removed);
    }

    public boolean isEmpty() {
        return renamed.isEmpty() && removed.isEmpty();
    }
}
