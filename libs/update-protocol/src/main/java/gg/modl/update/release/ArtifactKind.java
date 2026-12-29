package gg.modl.update.release;

import gg.modl.update.version.ReleaseVersion;

public enum ArtifactKind {
    SERVER("server", "modl-server-", ".jar"),
    EMBEDDED("embedded", "modl-embedded-", ".zip"),
    PLUGIN("plugin", "modl-", ".jar"),
    FABRIC("fabric", "modl-fabric-", ".jar"),
    NEOFORGE("neoforge", "modl-neoforge-", ".jar"),
    FORGE("forge", "modl-forge-", ".jar");

    private final String manifestKey;
    private final String prefix;
    private final String suffix;

    ArtifactKind(String manifestKey, String prefix, String suffix) {
        this.manifestKey = manifestKey;
        this.prefix = prefix;
        this.suffix = suffix;
    }

    public String manifestKey() {
        return manifestKey;
    }

    public String fileName(ReleaseVersion version) {
        return prefix + version + suffix;
    }

    public boolean namesSomeVersion(String fileName) {
        if (!fileName.startsWith(prefix) || !fileName.endsWith(suffix) || fileName.length() <= prefix.length() + suffix.length()) {
            return false;
        }
        return ReleaseVersion.tryParse(fileName.substring(prefix.length(), fileName.length() - suffix.length())) != null;
    }
}
