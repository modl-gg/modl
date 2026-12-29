package gg.modl.update.release;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public final class UpdateEligibility {
    public enum Reason {
        AVAILABLE,
        UPGRADE_PATH_UNSUPPORTED,
        UNMANAGED,
        DOCKER_PULL,
        PLUGIN_JAR_REQUIRED,
        HOST_TOO_OLD,
        LAUNCHER_TOO_OLD,
        JAVA_TOO_OLD,
        ARTIFACT_MISSING,
        SIGNING_KEY_UNKNOWN_TO_HOST,
        REQUIREMENT_UNKNOWN
    }

    public enum HostKind {
        EMBEDDED_PLUGIN,
        JAR_LAUNCHER,
        DOCKER,
        UNMANAGED
    }

    private final Reason reason;
    private final @Nullable ReleaseVersion requiredVersion;
    private final int requiredJava;

    private UpdateEligibility(Reason reason, @Nullable ReleaseVersion requiredVersion, int requiredJava) {
        this.reason = reason;
        this.requiredVersion = requiredVersion;
        this.requiredJava = requiredJava;
    }

    public static UpdateEligibility decide(SignedRelease release, Host host, ReleaseVersion running, int javaFeature) {
        ReleaseManifest manifest = release.manifest();
        ReleaseVersion minUpgradeFrom = manifest.minUpgradeFrom();
        if (minUpgradeFrom != null && running.isOlderThan(minUpgradeFrom)) {
            return new UpdateEligibility(Reason.UPGRADE_PATH_UNSUPPORTED, minUpgradeFrom, 0);
        }
        if (host.kind == HostKind.UNMANAGED) {
            return of(Reason.UNMANAGED);
        }
        if (!manifest.unknownRequirements().isEmpty()) {
            return of(Reason.REQUIREMENT_UNKNOWN);
        }
        if (host.kind == HostKind.DOCKER) {
            return of(manifest.imageDigest() == null ? Reason.ARTIFACT_MISSING : Reason.DOCKER_PULL);
        }
        ReleaseVersion hostVersion = host.requireVersion();
        if (host.kind == HostKind.EMBEDDED_PLUGIN) {
            if (!release.version().compatibleWith(hostVersion)) {
                return new UpdateEligibility(Reason.PLUGIN_JAR_REQUIRED, release.version(), 0);
            }
            if (!manifest.artifact(ArtifactKind.EMBEDDED).isPresent()) {
                return of(Reason.ARTIFACT_MISSING);
            }
            ReleaseVersion minHost = manifest.minHostVersion();
            if (minHost != null && minHost.isNewerThan(hostVersion)) {
                return new UpdateEligibility(Reason.HOST_TOO_OLD, minHost, 0);
            }
        } else {
            if (!manifest.artifact(ArtifactKind.SERVER).isPresent()) {
                return of(Reason.ARTIFACT_MISSING);
            }
            ReleaseVersion minLauncher = manifest.minLauncherVersion();
            if (minLauncher != null && minLauncher.isNewerThan(hostVersion)) {
                return new UpdateEligibility(Reason.LAUNCHER_TOO_OLD, minLauncher, 0);
            }
        }
        if (javaFeature < manifest.minJava()) {
            return new UpdateEligibility(Reason.JAVA_TOO_OLD, null, manifest.minJava());
        }
        if (!release.signedByAnyOf(host.keyIds)) {
            return of(Reason.SIGNING_KEY_UNKNOWN_TO_HOST);
        }
        return of(Reason.AVAILABLE);
    }

    private static UpdateEligibility of(Reason reason) {
        return new UpdateEligibility(reason, null, 0);
    }

    public Reason reason() {
        return reason;
    }

    public boolean installable() {
        return reason == Reason.AVAILABLE;
    }

    public @Nullable ReleaseVersion requiredVersion() {
        return requiredVersion;
    }

    public int requiredJava() {
        return requiredJava;
    }

    public static final class Host {
        private final HostKind kind;
        private final @Nullable ReleaseVersion version;
        private final Set<String> keyIds;

        private Host(HostKind kind, @Nullable ReleaseVersion version, Collection<String> keyIds) {
            this.kind = kind;
            this.version = version;
            this.keyIds = Collections.unmodifiableSet(new LinkedHashSet<String>(keyIds));
        }

        public static Host embeddedPlugin(ReleaseVersion pluginVersion, Collection<String> keyIds) {
            return new Host(HostKind.EMBEDDED_PLUGIN, pluginVersion, keyIds);
        }

        public static Host jarLauncher(ReleaseVersion launcherVersion, Collection<String> keyIds) {
            return new Host(HostKind.JAR_LAUNCHER, launcherVersion, keyIds);
        }

        public static Host docker() {
            return new Host(HostKind.DOCKER, null, Collections.<String>emptySet());
        }

        public static Host unmanaged() {
            return new Host(HostKind.UNMANAGED, null, Collections.<String>emptySet());
        }

        public HostKind kind() {
            return kind;
        }

        public @Nullable ReleaseVersion version() {
            return version;
        }

        public Set<String> keyIds() {
            return keyIds;
        }

        private ReleaseVersion requireVersion() {
            if (version == null) {
                throw new IllegalStateException("A " + kind + " host has a version");
            }
            return version;
        }
    }
}
