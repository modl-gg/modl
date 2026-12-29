package gg.modl.update.plugin;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class UnmetRequirement {
    private final String name;
    private final String needed;
    private final @Nullable String installed;

    public UnmetRequirement(String name, String needed, @Nullable String installed) {
        this.name = HeaderFields.safeValue(name);
        this.needed = HeaderFields.safeValue(needed);
        this.installed = installed == null ? null : HeaderFields.safeValue(installed);
    }

    public String name() {
        return name;
    }

    public String displayName() {
        return RequirementNames.displayed(name);
    }

    public String needed() {
        return needed;
    }

    public @Nullable String installed() {
        return installed;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof UnmetRequirement)) {
            return false;
        }
        UnmetRequirement that = (UnmetRequirement) other;
        return name.equals(that.name) && needed.equals(that.needed) && Objects.equals(installed, that.installed);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, needed, installed);
    }

    @Override
    public String toString() {
        return name + " " + needed + " (installed: " + installed + ")";
    }
}
