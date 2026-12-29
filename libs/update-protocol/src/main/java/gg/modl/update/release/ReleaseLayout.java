package gg.modl.update.release;

import gg.modl.update.version.ReleaseVersion;

public final class ReleaseLayout {
    private final String baseUrl;

    public ReleaseLayout(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    public String latestReleaseFile() {
        return baseUrl + "/latest/download/" + SignedRelease.ENVELOPE_FILE;
    }

    public String releaseFile(ReleaseVersion version) {
        return file(version, SignedRelease.ENVELOPE_FILE);
    }

    public String file(ReleaseVersion version, String name) {
        return baseUrl + "/download/v" + version + "/" + name;
    }
}
