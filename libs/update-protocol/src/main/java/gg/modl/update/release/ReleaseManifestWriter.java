package gg.modl.update.release;

import gg.modl.update.json.Json;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ReleaseManifestWriter {
    private final ReleaseVersion version;
    private @Nullable String commit;
    private @Nullable Instant publishedAt;
    private boolean critical;
    private @Nullable ReleaseVersion minUpgradeFrom;
    private int minJava;
    private @Nullable ReleaseVersion minHostVersion;
    private @Nullable ReleaseVersion minLauncherVersion;
    private final Map<ArtifactKind, ReleaseArtifact> artifacts = new EnumMap<ArtifactKind, ReleaseArtifact>(ArtifactKind.class);
    private @Nullable String imageRepository;
    private @Nullable String imageDigest;
    private final Set<String> revokedKeys = new LinkedHashSet<String>();

    private ReleaseManifestWriter(ReleaseVersion version) {
        this.version = version;
    }

    public static ReleaseManifestWriter forVersion(ReleaseVersion version) {
        return new ReleaseManifestWriter(version);
    }

    public ReleaseManifestWriter commit(String value) {
        this.commit = value;
        return this;
    }

    public ReleaseManifestWriter publishedAt(Instant value) {
        this.publishedAt = value;
        return this;
    }

    public ReleaseManifestWriter critical(boolean value) {
        this.critical = value;
        return this;
    }

    public ReleaseManifestWriter minUpgradeFrom(ReleaseVersion value) {
        this.minUpgradeFrom = value;
        return this;
    }

    public ReleaseManifestWriter minJava(int value) {
        this.minJava = value;
        return this;
    }

    public ReleaseManifestWriter minHostVersion(@Nullable ReleaseVersion value) {
        this.minHostVersion = value;
        return this;
    }

    public ReleaseManifestWriter minLauncherVersion(@Nullable ReleaseVersion value) {
        this.minLauncherVersion = value;
        return this;
    }

    public ReleaseManifestWriter artifact(ArtifactKind kind, String sha256, long size) {
        artifacts.put(kind, ReleaseArtifact.pinned(kind, version, sha256, size));
        return this;
    }

    public ReleaseManifestWriter image(String repository, String digest) {
        this.imageRepository = repository;
        this.imageDigest = digest;
        return this;
    }

    public ReleaseManifestWriter revokeKey(String keyId) {
        revokedKeys.add(keyId);
        return this;
    }

    public byte[] write() {
        byte[] payload = Json.write(toJson());
        try {
            ReleaseManifest.parse(payload);
        } catch (ReleaseVerificationException e) {
            throw new IllegalStateException("The written release manifest does not read back: " + e.getMessage(), e);
        }
        return payload;
    }

    private Map<String, Object> toJson() {
        String checkedCommit = require(commit, "commit");
        if (!Rc1ReaderFields.COMMIT.matcher(checkedCommit).matches()) {
            throw new IllegalStateException("The release commit must be 40 lowercase hex characters");
        }
        String repository = require(imageRepository, "image repository");
        String digest = require(imageDigest, "image digest");
        if (!Rc1ReaderFields.IMAGE_REPOSITORY.matcher(repository).matches() || !ReleaseManifest.IMAGE_DIGEST.matcher(digest).matches()) {
            throw new IllegalStateException("The release image is invalid");
        }
        if (minJava < ReleaseManifest.MIN_JAVA || minJava > ReleaseManifest.MAX_JAVA) {
            throw new IllegalStateException("The release minJava is invalid");
        }
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("format", ReleaseManifest.FORMAT);
        json.put("product", ReleaseManifest.PRODUCT);
        json.put("version", version.toString());
        json.put("channel", ReleaseManifest.channelOf(version));
        json.put("commit", checkedCommit);
        json.put("publishedAt", require(publishedAt, "publication time").toString());
        json.put("critical", critical);
        json.put("minUpgradeFrom", require(minUpgradeFrom, "minUpgradeFrom").toString());
        json.put("minJava", minJava);
        json.put("launcherApi", Rc1ReaderFields.LAUNCHER_API);
        json.put("embeddedHostApi", Rc1ReaderFields.EMBEDDED_HOST_API);
        Map<String, Object> requires = requirements();
        if (!requires.isEmpty()) {
            json.put("requires", requires);
        }
        json.put("artifacts", artifactsJson());
        Map<String, Object> image = new LinkedHashMap<String, Object>();
        image.put("repository", repository);
        image.put("digest", digest);
        json.put("image", image);
        if (!revokedKeys.isEmpty()) {
            List<Object> revoked = new ArrayList<Object>(revokedKeys);
            json.put("revokedKeys", revoked);
        }
        return json;
    }

    private Map<String, Object> requirements() {
        Map<String, Object> requires = new LinkedHashMap<String, Object>();
        if (minHostVersion != null) {
            requires.put(ReleaseManifest.REQUIRES_HOST, minHostVersion.toString());
        }
        if (minLauncherVersion != null) {
            requires.put(ReleaseManifest.REQUIRES_LAUNCHER, minLauncherVersion.toString());
        }
        return requires;
    }

    private Map<String, Object> artifactsJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        for (ArtifactKind kind : ArtifactKind.values()) {
            ReleaseArtifact artifact = artifacts.get(kind);
            if (artifact == null) {
                throw new IllegalStateException("The release lists no " + kind.manifestKey() + " artifact");
            }
            json.put(kind.manifestKey(), artifact.toJson());
        }
        return json;
    }

    private static <T> T require(@Nullable T value, String what) {
        if (value == null) {
            throw new IllegalStateException("The release " + what + " is not set");
        }
        return value;
    }
}
