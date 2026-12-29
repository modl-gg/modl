package gg.modl.update.release;

import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.Json;
import gg.modl.update.json.JsonFields;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public final class ReleaseManifest {
    public static final int FORMAT = 1;
    public static final String PRODUCT = "modl";
    public static final String STABLE_CHANNEL = "stable";
    public static final String PRERELEASE_CHANNEL = "prerelease";

    static final Pattern IMAGE_DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");
    static final Pattern KEY_ID = Pattern.compile("[0-9a-f]{" + ReleaseKeys.KEY_ID_LENGTH + "}");
    static final int MIN_JAVA = 8;
    static final int MAX_JAVA = 1000;
    static final String REQUIRES_HOST = "host";
    static final String REQUIRES_LAUNCHER = "launcher";

    private static final Set<String> KNOWN_REQUIREMENTS =
        Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(REQUIRES_HOST, REQUIRES_LAUNCHER)));

    private final ReleaseVersion version;
    private final @Nullable Instant publishedAt;
    private final boolean critical;
    private final @Nullable ReleaseVersion minUpgradeFrom;
    private final int minJava;
    private final @Nullable ReleaseVersion minHostVersion;
    private final @Nullable ReleaseVersion minLauncherVersion;
    private final Map<ArtifactKind, ReleaseArtifact> artifacts;
    private final @Nullable String imageDigest;
    private final Set<String> revokedKeys;
    private final Set<String> unknownRequirements;

    private ReleaseManifest(Builder builder) {
        this.version = builder.version;
        this.publishedAt = builder.publishedAt;
        this.critical = builder.critical;
        this.minUpgradeFrom = builder.minUpgradeFrom;
        this.minJava = builder.minJava;
        this.minHostVersion = builder.minHostVersion;
        this.minLauncherVersion = builder.minLauncherVersion;
        this.artifacts = Collections.unmodifiableMap(new EnumMap<ArtifactKind, ReleaseArtifact>(builder.artifacts));
        this.imageDigest = builder.imageDigest;
        this.revokedKeys = Collections.unmodifiableSet(new LinkedHashSet<String>(builder.revokedKeys));
        this.unknownRequirements = Collections.unmodifiableSet(new LinkedHashSet<String>(builder.unknownRequirements));
    }

    static ReleaseManifest parse(byte[] payload) throws ReleaseVerificationException {
        Map<String, Object> values;
        try {
            values = Json.readObject(payload);
        } catch (IOException e) {
            throw new ReleaseVerificationException(ReleaseVerificationException.Reason.INVALID_MANIFEST,
                "The release manifest is not valid JSON (" + e.getMessage() + ")", e);
        }
        JsonFields fields = new JsonFields(values, "The release manifest");
        try {
            requireFormat(fields.integer("format"));
            return read(fields);
        } catch (InvalidJsonFieldException e) {
            throw new ReleaseVerificationException(ReleaseVerificationException.Reason.INVALID_MANIFEST, e.getMessage(), e);
        }
    }

    private static void requireFormat(int format) throws ReleaseVerificationException {
        if (format > FORMAT) {
            throw new ReleaseVerificationException(ReleaseVerificationException.Reason.UNSUPPORTED_FORMAT,
                "The release manifest has format " + format + ", which this modl does not read; update modl manually");
        }
        if (format != FORMAT) {
            throw new ReleaseVerificationException(ReleaseVerificationException.Reason.INVALID_MANIFEST,
                "The release manifest has an invalid format " + format);
        }
    }

    private static ReleaseManifest read(JsonFields fields) throws InvalidJsonFieldException {
        if (!PRODUCT.equals(fields.text("product"))) {
            throw new InvalidJsonFieldException("The release manifest is not for " + PRODUCT);
        }
        Builder builder = new Builder(fields.version("version"), fields.integer("minJava"));
        String channel = fields.optionalText("channel");
        if (channel != null && !channel.equals(channelOf(builder.version))) {
            throw new InvalidJsonFieldException("The release manifest channel does not match version " + builder.version);
        }
        builder.publishedAt = fields.optionalInstant("publishedAt");
        builder.critical = fields.optionalFlag("critical", false);
        builder.minUpgradeFrom = fields.optionalVersion("minUpgradeFrom");
        JsonFields requires = fields.optionalObject("requires");
        if (requires != null) {
            builder.minHostVersion = requires.optionalVersion(REQUIRES_HOST);
            builder.minLauncherVersion = requires.optionalVersion(REQUIRES_LAUNCHER);
            for (String name : requires.names()) {
                if (!KNOWN_REQUIREMENTS.contains(name)) {
                    builder.unknownRequirements.add(name);
                }
            }
        }
        JsonFields artifactFields = fields.object("artifacts");
        for (ArtifactKind kind : ArtifactKind.values()) {
            JsonFields artifact = artifactFields.optionalObject(kind.manifestKey());
            if (artifact != null) {
                builder.artifacts.put(kind, ReleaseArtifact.parse(kind, builder.version, artifact));
            }
        }
        JsonFields image = fields.optionalObject("image");
        builder.imageDigest = image == null ? null : image.optionalText("digest");
        builder.revokedKeys.addAll(fields.optionalTexts("revokedKeys"));
        return builder.build();
    }

    static String channelOf(ReleaseVersion version) {
        return version.isPrerelease() ? PRERELEASE_CHANNEL : STABLE_CHANNEL;
    }

    public ReleaseVersion version() {
        return version;
    }

    public @Nullable Instant publishedAt() {
        return publishedAt;
    }

    public boolean critical() {
        return critical;
    }

    public @Nullable ReleaseVersion minUpgradeFrom() {
        return minUpgradeFrom;
    }

    public int minJava() {
        return minJava;
    }

    public @Nullable ReleaseVersion minHostVersion() {
        return minHostVersion;
    }

    public @Nullable ReleaseVersion minLauncherVersion() {
        return minLauncherVersion;
    }

    public Optional<ReleaseArtifact> artifact(ArtifactKind kind) {
        return Optional.ofNullable(artifacts.get(kind));
    }

    public @Nullable String imageDigest() {
        return imageDigest;
    }

    public Set<String> revokedKeys() {
        return revokedKeys;
    }

    public Set<String> unknownRequirements() {
        return unknownRequirements;
    }

    static final class Builder {
        private final ReleaseVersion version;
        private final int minJava;
        private @Nullable Instant publishedAt;
        private boolean critical;
        private @Nullable ReleaseVersion minUpgradeFrom;
        private @Nullable ReleaseVersion minHostVersion;
        private @Nullable ReleaseVersion minLauncherVersion;
        private final Map<ArtifactKind, ReleaseArtifact> artifacts = new EnumMap<ArtifactKind, ReleaseArtifact>(ArtifactKind.class);
        private @Nullable String imageDigest;
        private final Set<String> revokedKeys = new LinkedHashSet<String>();
        private final Set<String> unknownRequirements = new LinkedHashSet<String>();

        Builder(ReleaseVersion version, int minJava) {
            this.version = version;
            this.minJava = minJava;
        }

        ReleaseManifest build() throws InvalidJsonFieldException {
            if (minJava < MIN_JAVA || minJava > MAX_JAVA) {
                throw new InvalidJsonFieldException("The release manifest has an invalid minJava");
            }
            if (minUpgradeFrom != null && minUpgradeFrom.isNewerThan(version)) {
                throw new InvalidJsonFieldException("The release manifest minUpgradeFrom is newer than its version");
            }
            if (minHostVersion != null && minHostVersion.isNewerThan(version)) {
                throw new InvalidJsonFieldException("The release manifest requires a host newer than itself");
            }
            if (minLauncherVersion != null && minLauncherVersion.isNewerThan(version)) {
                throw new InvalidJsonFieldException("The release manifest requires.launcher is newer than its version");
            }
            if (imageDigest != null && !IMAGE_DIGEST.matcher(imageDigest).matches()) {
                throw new InvalidJsonFieldException("The release manifest has an invalid image digest");
            }
            for (String keyId : revokedKeys) {
                if (!KEY_ID.matcher(keyId).matches()) {
                    throw new InvalidJsonFieldException("The release manifest revokes an invalid key id");
                }
            }
            return new ReleaseManifest(this);
        }
    }
}
