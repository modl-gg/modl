package gg.modl.update;

import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.host.HostLocks;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.plugin.PluginServerRole;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStage;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.KeyRevocations;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.ReleaseManifestWriter;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.CommittedUpdate;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.state.Heartbeat;
import gg.modl.update.state.PluginUpdateFiles;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateDirection;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;
import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class SurfaceFixtures {
    public static final String EMBEDDED_HOST_CONTRACT = "embedded-host-contract.txt";
    public static final String EMBEDDED_HOST_CONTRACT_HEADER = "modl-embedded-host-contract 1";
    public static final String COMPATIBILITY_HANDSHAKE = "compatibility-handshake.txt";
    public static final String COMPATIBILITY_HANDSHAKE_HEADER = "modl-compatibility-handshake 1";
    public static final String RELEASE_FILE = "release-file.txt";
    public static final String RELEASE_FILE_HEADER = "modl-release-file 1";
    public static final String STATE_FILES = "state-files.txt";
    public static final String STATE_FILES_HEADER = "modl-update-state-files 1";
    public static final String PLUGIN_REQUIREMENTS = "plugin-requirements.txt";
    public static final String HOST_LOCKS = "host-locks.txt";
    public static final String HOST_LOCKS_HEADER = "modl-host-locks 1";

    private static final Instant SAMPLE_TIME = Instant.parse("2026-12-01T12:00:00Z");
    private static final ReleaseVersion FROM = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion TO = ReleaseVersion.parse("3.0.1");

    private SurfaceFixtures() {
    }

    public static List<String> lines(String fixture) {
        try (InputStream in = SurfaceFixtures.class.getResourceAsStream(fixture)) {
            if (in == null) {
                throw new IllegalStateException("Missing surface fixture " + fixture);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            List<String> lines = new ArrayList<String>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                lines.add(line);
            }
            return lines;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read surface fixture " + fixture, e);
        }
    }

    public static List<String> embeddedHostContract() {
        List<String> lines = new ArrayList<String>();
        lines.add(EMBEDDED_HOST_CONTRACT_HEADER);
        for (EmbeddedHostContract.Key key : EmbeddedHostContract.Key.values()) {
            lines.add(key.fixtureLine());
        }
        return lines;
    }

    public static List<String> hostLocks() {
        List<String> lines = new ArrayList<String>();
        lines.add(HOST_LOCKS_HEADER);
        lines.add("registry " + HostLocks.REGISTRY_NAME + " " + HostLocks.REGISTRY_OPERATION + "(java.lang.Object,java.lang.Object)");
        for (HostLocks.RegistryEntry entry : HostLocks.RegistryEntry.values()) {
            lines.add(entry.fixtureLine());
        }
        return lines;
    }

    public static List<String> compatibilityHandshake() {
        List<String> lines = new ArrayList<String>();
        lines.add(COMPATIBILITY_HANDSHAKE_HEADER);
        lines.add("request-header plugin-version " + CompatibilityHeaders.PLUGIN_VERSION);
        lines.add("request-header boot-id " + CompatibilityHeaders.BOOT_ID + " max " + CompatibilityHeaders.MAX_BOOT_ID_LENGTH);
        lines.add("request-header platform " + CompatibilityHeaders.PLATFORM + " max " + CompatibilityHeaders.MAX_PLATFORM_LENGTH);
        lines.add("request-header server-role " + CompatibilityHeaders.SERVER_ROLE);
        for (PluginServerRole role : PluginServerRole.values()) {
            lines.add("server-role value " + role.name());
        }
        lines.add("request-header plugin-update " + CompatibilityHeaders.PLUGIN_UPDATE + " max " + CompatibilityHeaders.MAX_PLUGIN_UPDATE_LENGTH);
        lines.add("response-header compatibility " + CompatibilityHeaders.COMPATIBILITY);
        lines.add("response-header server-version " + CompatibilityHeaders.SERVER_VERSION);
        lines.add("response-header plugin-target " + CompatibilityHeaders.PLUGIN_TARGET + " max " + CompatibilityHeaders.MAX_PLUGIN_TARGET_LENGTH);
        lines.add("refusal " + CompatibilityHeaders.REFUSAL_STATUS + " " + CompatibilityHeaders.VERSION_MISMATCH_CODE);
        lines.add("missing-version " + CompatibilityHeaders.REQUIRED_STATUS + " " + CompatibilityHeaders.PLUGIN_VERSION_REQUIRED_CODE);
        for (VersionCompatibility compatibility : VersionCompatibility.values()) {
            lines.add("compatibility " + compatibility.name());
        }
        lines.add("realtime-close version-mismatch " + CompatibilityHeaders.VERSION_MISMATCH_CLOSE_CODE);
        lines.add("plugin-target " + new PluginUpdateTarget(TO, true, 1).toHeader());
        lines.add("plugin-update " + PluginUpdateReport.of(PluginUpdateStatus.READY, TO).toHeader());
        lines.add("plugin-update " + PluginUpdateReport.blocked(TO, new UnmetRequirement(PluginRequirements.JAVA, "21", "17")).toHeader());
        headerValues("status", PluginUpdateStatus.class, PluginUpdateStatus.OTHER, lines);
        headerValues("problem", PluginUpdateProblem.class, PluginUpdateProblem.OTHER, lines);
        return lines;
    }

    private static <E extends Enum<E>> void headerValues(String field, Class<E> type, E fallback, List<String> lines) {
        for (E value : type.getEnumConstants()) {
            if (value != fallback) {
                lines.add("plugin-update " + field + " value " + value.name());
            }
        }
    }

    public static List<String> pluginRequirements() {
        return Arrays.asList(
            PluginRequirements.HEADER,
            "needs SPIGOT java 8",
            "needs SPIGOT packetevents 2.15.1",
            "needs FABRIC/1.21.1 fabricloader 0.20.1",
            "breaks FABRIC/1.21.1 packetevents 2.14.0 2.15.1");
    }

    public static List<String> releaseFile() {
        ReleaseManifestWriter writer = TestReleases.manifest(TO.toString())
            .critical(true)
            .minHostVersion(FROM)
            .minLauncherVersion(FROM)
            .revokeKey("0123456789abcdef");
        TestReleases signer = TestReleases.create();
        ReleaseKeys keys = signer.keys();
        byte[] envelope = TestReleases.envelopeSignedBy(writer.write(), Arrays.asList(signer, TestReleases.create()));
        List<String> lines = new ArrayList<String>();
        lines.add(RELEASE_FILE_HEADER);
        Map<String, Object> envelopeJson = TestReleases.readJson(envelope);
        lines.addAll(JsonShape.of("envelope", envelopeJson));
        lines.addAll(JsonShape.requires("envelope", envelopeJson, json -> SignedRelease.verify(json, keys)));
        Map<String, Object> manifestJson = TestReleases.readJson(writer.write());
        lines.addAll(JsonShape.of("manifest", manifestJson));
        lines.addAll(JsonShape.requires("manifest", manifestJson, json -> SignedRelease.verify(signer.envelope(json), keys)));
        return lines;
    }

    public static List<String> stateFiles(Path dataDirectory) throws IOException {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction sample = UpdateTransaction.builder("sample", TransactionKind.JAR, FROM, TO, SAMPLE_TIME)
            .fromArtifact(files.relativeArtifact(FROM, ArtifactKind.SERVER))
            .toArtifact(files.relativeArtifact(TO, ArtifactKind.SERVER))
            .databaseId("sample-database")
            .build()
            .migrating(true, "pre-update-sample.zip", TestReleases.PLACEHOLDER_SHA256)
            .timedOut(SAMPLE_TIME, "sample failure")
            .withHeartbeat(Heartbeat.at(SAMPLE_TIME, 60));
        files.writePending(sample);
        files.writeCommitted(new CommittedUpdate("sample", TransactionKind.JAR, TO, files.relativeArtifact(TO, ArtifactKind.SERVER),
            SAMPLE_TIME));
        files.writeLastFailure(FailedUpdate.of(sample, SAMPLE_TIME, true));
        files.recordRevokedKeys(KeyRevocations.of(Collections.singletonMap("0123456789abcdef", Collections.singleton("fedcba9876543210"))));
        List<String> lines = new ArrayList<String>();
        lines.add(STATE_FILES_HEADER);
        stateFile(files.pendingFile(), UpdateTransaction.FORMAT, files::readPending, lines);
        openValues(UpdateFiles.PENDING, "kind", TransactionKind.class, TransactionKind.OTHER, lines);
        openValues(UpdateFiles.PENDING, "phase", UpdatePhase.class, UpdatePhase.UNKNOWN, lines);
        lines.add(UpdateFiles.PENDING + " direction closed " + names(UpdateDirection.values()));
        stateFile(files.committedFile(), CommittedUpdate.FORMAT, files::readCommitted, lines);
        openValues(UpdateFiles.COMMITTED, "kind", TransactionKind.class, TransactionKind.OTHER, lines);
        stateFile(files.lastFailureFile(), FailedUpdate.FORMAT, files::readLastFailure, lines);
        stateFile(files.root().resolve(UpdateFiles.REVOKED_KEYS), UpdateFiles.REVOKED_KEYS_FORMAT, files::readRevokedKeys, lines);
        PluginUpdateFiles pluginFiles = new PluginUpdateFiles(files);
        PluginUpdate update = PluginUpdate.staged(FROM, new PluginUpdateTarget(TO, true, 1), SAMPLE_TIME).placed()
            .returning(PluginUpdateProblem.START_FAILED, "sample failure");
        pluginFiles.change(empty -> empty.with(update));
        pluginFiles.recordStart(FROM, SAMPLE_TIME);
        pluginFiles.change(refused -> refused.accepting(update, SAMPLE_TIME).with(update));
        stateFile(files.pluginUpdateFile(), PluginUpdateRecord.FORMAT, pluginFiles::read, lines);
        openValues(UpdateFiles.PLUGIN_UPDATE, "current.stage", PluginUpdateStage.class, PluginUpdateStage.UNKNOWN, lines);
        openValues(UpdateFiles.PLUGIN_UPDATE, "current.problem", PluginUpdateProblem.class, PluginUpdateProblem.OTHER, lines);
        openValues(UpdateFiles.PLUGIN_UPDATE, "refused.problem", PluginUpdateProblem.class, PluginUpdateProblem.OTHER, lines);
        return lines;
    }

    private static void stateFile(Path file, int format, StateReader reader, List<String> lines) throws IOException {
        String name = file.getFileName().toString();
        byte[] written = Files.readAllBytes(file);
        Map<String, Object> json = TestReleases.readJson(written);
        lines.add(name + " format " + format);
        lines.addAll(JsonShape.of(name, json));
        lines.addAll(JsonShape.requires(name, json, content -> {
            Files.write(file, content);
            reader.read();
        }));
        Files.write(file, written);
    }

    private interface StateReader {
        @Nullable Object read() throws UpdateStateException;
    }

    private static <E extends Enum<E>> void openValues(String file, String field, Class<E> type, E fallback, List<String> lines) {
        for (E value : type.getEnumConstants()) {
            if (value != fallback) {
                lines.add(file + " " + field + " value " + value.name());
            }
        }
    }

    private static String names(Enum<?>[] values) {
        List<String> names = new ArrayList<String>();
        for (Enum<?> value : values) {
            names.add(value.name());
        }
        return String.join(" ", names);
    }
}
