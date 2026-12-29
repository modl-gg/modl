package gg.modl.backend.update.install;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

@FunctionalInterface
public interface UpdateAudit {
    void record(String description, @Nullable String requestedBy);

    static String startedDescription(ReleaseVersion from, ReleaseVersion to) {
        return "Update from modl " + from + " to " + to + " started";
    }
}
