package gg.modl.minecraft.api.http.request;

import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@EqualsAndHashCode
@ToString
public final class RolePermissionChange {
    private final List<String> grant;
    private final List<String> revoke;

    private RolePermissionChange(List<String> grant, List<String> revoke) {
        this.grant = Collections.unmodifiableList(grant);
        this.revoke = Collections.unmodifiableList(revoke);
    }

    public static RolePermissionChange between(Collection<String> before, Collection<String> after) {
        return new RolePermissionChange(missingFrom(before, after), missingFrom(after, before));
    }

    private static List<String> missingFrom(Collection<String> reference, Collection<String> candidates) {
        Set<String> present = new HashSet<>(reference);
        List<String> missing = new ArrayList<>();
        for (String candidate : new HashSet<>(candidates))
            if (!present.contains(candidate)) missing.add(candidate);
        Collections.sort(missing);
        return missing;
    }

    public List<String> getGrant() {
        return grant;
    }

    public List<String> getRevoke() {
        return revoke;
    }

    public boolean isEmpty() {
        return grant.isEmpty() && revoke.isEmpty();
    }
}
