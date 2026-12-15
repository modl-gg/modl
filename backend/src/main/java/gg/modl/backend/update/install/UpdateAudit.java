package gg.modl.backend.update.install;

import gg.modl.update.ReleaseVersion;

@FunctionalInterface
public interface UpdateAudit {
    void record(String description, String requestedBy);

    static String startedDescription(ReleaseVersion from, ReleaseVersion to) {
        return "Update from modl " + from + " to " + to + " started";
    }
}
