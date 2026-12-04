package gg.modl.backend.role.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record RolePermissionChange(Set<String> grant, Set<String> revoke) {
    private static final String OVERLAP_MESSAGE = "A permission cannot be granted and revoked in the same change";

    public RolePermissionChange {
        grant = Collections.unmodifiableSet(new LinkedHashSet<>(grant));
        revoke = Collections.unmodifiableSet(new LinkedHashSet<>(revoke));
        if (grant.stream().anyMatch(revoke::contains)) {
            throw new ValidationException(OVERLAP_MESSAGE);
        }
    }

    public static RolePermissionChange of(Collection<String> grant, Collection<String> revoke) {
        return new RolePermissionChange(new LinkedHashSet<>(grant), new LinkedHashSet<>(revoke));
    }

    public List<String> applyTo(List<String> current) {
        LinkedHashSet<String> result = new LinkedHashSet<>(current);
        result.removeAll(revoke);
        result.addAll(grant);
        return List.copyOf(result);
    }
}
