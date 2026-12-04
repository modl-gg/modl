package gg.modl.backend.role.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class RoleChangeDescriptions {
    private RoleChangeDescriptions() {
    }

    record OrderChange(String roleName, int previousOrder, int order) {
    }

    static String created(String name) {
        return "Created staff role: " + name;
    }

    static String deleted(String name) {
        return "Deleted staff role: " + name;
    }

    static String updated(String previousName, List<String> previousPermissions, String name, List<String> permissions) {
        List<String> details = new ArrayList<>();
        if (!previousName.equals(name)) {
            details.add("renamed from " + previousName);
        }
        permissionDiff(previousPermissions, permissions).ifPresent(details::add);
        String summary = "Updated staff role: " + name;
        return details.isEmpty() ? summary : summary + " (" + String.join("; ", details) + ")";
    }

    static Optional<String> permissionsChanged(String name, List<String> previousPermissions, List<String> permissions) {
        return permissionDiff(previousPermissions, permissions)
            .map(diff -> "Changed the permissions of staff role " + name + ": " + diff);
    }

    static Optional<String> reordered(List<OrderChange> changes) {
        if (changes.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("Reordered staff roles: " + serialList(changes.stream()
            .map(change -> change.roleName() + " from " + change.previousOrder() + " to " + change.order())
            .toList()));
    }

    private static Optional<String> permissionDiff(List<String> previousPermissions, List<String> permissions) {
        List<String> added = missingFrom(previousPermissions, permissions);
        List<String> removed = missingFrom(permissions, previousPermissions);
        List<String> parts = new ArrayList<>();
        if (!added.isEmpty()) {
            parts.add("added " + serialList(added));
        }
        if (!removed.isEmpty()) {
            parts.add("removed " + serialList(removed));
        }
        return parts.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", parts));
    }

    private static List<String> missingFrom(List<String> reference, List<String> candidates) {
        Set<String> present = new HashSet<>(reference);
        return candidates.stream().filter(candidate -> !present.contains(candidate)).distinct().toList();
    }

    private static String serialList(List<String> items) {
        return switch (items.size()) {
            case 0 -> "";
            case 1 -> items.getFirst();
            case 2 -> items.get(0) + " and " + items.get(1);
            default -> String.join(", ", items.subList(0, items.size() - 1)) + ", and " + items.getLast();
        };
    }
}
