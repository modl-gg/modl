package gg.modl.update;

public enum ArtifactKind {
    SERVER("server", "modl-server-", ".jar", true),
    EMBEDDED("embedded", "modl-embedded-", ".zip", true),
    PLUGIN("plugin", "modl-", ".jar", true),
    FABRIC("fabric", "modl-fabric-", ".jar", false);

    private final String manifestKey;
    private final String prefix;
    private final String suffix;
    private final boolean requiredInEveryRelease;

    ArtifactKind(String manifestKey, String prefix, String suffix, boolean requiredInEveryRelease) {
        this.manifestKey = manifestKey;
        this.prefix = prefix;
        this.suffix = suffix;
        this.requiredInEveryRelease = requiredInEveryRelease;
    }

    public String manifestKey() {
        return manifestKey;
    }

    public boolean requiredInEveryRelease() {
        return requiredInEveryRelease;
    }

    public String fileName(ReleaseVersion version) {
        return prefix + version + suffix;
    }
}
