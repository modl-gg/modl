package gg.modl.minecraft.core.selfupdate;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.download.RetryPolicy;
import com.alessiodp.libby.logging.Logger;
import gg.modl.minecraft.core.PluginJarLayout;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionMode;
import gg.modl.minecraft.core.embedded.ReleaseMirrorFixture;
import gg.modl.minecraft.core.embedded.payload.DebugLogAdapter;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestUpdateSite;
import gg.modl.update.TestReleases;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.KeyRevocations;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.PluginUpdateFiles;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class ServerFolder implements AutoCloseable {
    static final ReleaseVersion OLD = ReleaseVersion.parse("3.0.0");
    static final ReleaseVersion PATCH = ReleaseVersion.parse("3.0.1");
    static final ReleaseVersion NEXT_LINE = ReleaseVersion.parse("3.1.0");
    static final String JAR_NAME = "modl by hand.jar";
    static final String REQUIREMENTS = PluginRequirements.HEADER
            + "\nneeds SPIGOT java 8\nneeds SPIGOT packetevents 2.15.1\nneeds VELOCITY java 17\n";
    private static final ConnectionConfig CONFIG = ConnectionConfig.builder().mode(ConnectionMode.REMOTE).build();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC);
    private static final long WAIT_NANOS = 30_000_000_000L;

    final RecordingPluginLogger logger = new RecordingPluginLogger();
    final Path plugins;
    final Path jar;
    final Path updateFolder;
    final UpdateFiles files;
    final UpdateFiles panelFiles;
    final PluginUpdateFiles records;
    final ReleaseMirrorFixture mirror = ReleaseMirrorFixture.start();
    private final TestReleases signer = TestReleases.create();
    private final TestReleases recovery = TestReleases.create();
    private boolean usesUpdateFolder;
    private boolean installsUpdates = true;
    private boolean windows;
    private ReleaseKeys keys = TestReleases.keys(signer, recovery);
    private HostedPanel panel = HostedPanel.NONE;
    private TestUpdateSite site;
    private FolderClaim claim;

    ServerFolder(Path root) throws IOException {
        plugins = Files.createDirectories(root.resolve("plugins"));
        jar = Files.write(plugins.resolve(JAR_NAME), jarOf(OLD, REQUIREMENTS));
        updateFolder = plugins.resolve("update");
        files = new UpdateFiles(plugins.resolve("modl"));
        panelFiles = new UpdateFiles(plugins.resolve("modl/server/data"));
        records = new PluginUpdateFiles(files);
        site = TestUpdateSite.swappedAtStop(jar);
    }

    ServerFolder withUpdateFolder() {
        usesUpdateFolder = true;
        site = TestUpdateSite.withUpdateFolder(jar, updateFolder);
        return this;
    }

    ServerFolder updatesTurnedOff() {
        installsUpdates = false;
        return this;
    }

    ServerFolder builtWithoutReleaseKeys() {
        keys = ReleaseKeys.parse("");
        return this;
    }

    ServerFolder onWindows() {
        windows = true;
        return this;
    }

    ServerFolder hosting(HostedPanel hosted) {
        panel = hosted;
        return this;
    }

    TestUpdateSite site() {
        return site;
    }

    static byte[] jarOf(ReleaseVersion version) {
        return jarOf(version, REQUIREMENTS);
    }

    static byte[] jarOf(ReleaseVersion version, String requirements) {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(content)) {
            entry(zip, PluginJarLayout.EMBEDDED_PAYLOAD_PIN, "version " + version + "\n");
            entry(zip, PluginRequirements.ENTRY, requirements);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return content.toByteArray();
    }

    private static void entry(ZipOutputStream zip, String name, String text) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    ServerFolder published(ReleaseVersion version) {
        return published(version, jarOf(version), signer);
    }

    ServerFolder published(ReleaseVersion version, byte[] content, TestReleases signedBy) {
        mirror.publish(version.toString(), SignedRelease.ENVELOPE_FILE,
                signedBy.envelope(TestReleases.manifest(version.toString(), Collections.singletonMap(ArtifactKind.PLUGIN, content))));
        mirror.publish(version.toString(), ArtifactKind.PLUGIN.fileName(version), content);
        return this;
    }

    TestReleases signer() {
        return signer;
    }

    KeyRevocations signingKeyRevoked() {
        return KeyRevocations.of(Collections.singletonMap(signer.keyId(), Collections.singleton(recovery.keyId())));
    }

    void replacePublishedJar(ReleaseVersion version, byte[] content) {
        mirror.publish(version.toString(), ArtifactKind.PLUGIN.fileName(version), content);
    }

    int downloads(ReleaseVersion version) {
        return mirror.requests(version.toString(), ArtifactKind.PLUGIN.fileName(version));
    }

    SelfUpdateAgent agent(ReleaseVersion running) {
        Map<String, String> switches = Collections.singletonMap("MODL_UPDATE_BASE_URL", mirror.baseUrl());
        claim = new FolderClaim(files, logger);
        return new SelfUpdateAgent(running, site, files, panelFiles, claim, keys,
                new ArtifactDownloader(new Logger(new DebugLogAdapter(logger)), RetryPolicy.of(1, 0)),
                config -> new SelfUpdateSettings(installsUpdates, switches), false, windows, CLOCK, logger);
    }

    void crash() {
        claim.release();
    }

    SelfUpdateAgent started(ReleaseVersion running) {
        SelfUpdateAgent agent = agent(running);
        agent.begin();
        agent.configure(CONFIG, panel);
        return agent;
    }

    void applyUpdateFolder() throws IOException {
        Path waiting = updateFolder.resolve(JAR_NAME);
        if (usesUpdateFolder && Files.exists(waiting)) Files.move(waiting, jar, StandardCopyOption.REPLACE_EXISTING);
    }

    byte[] installedJar() throws IOException {
        return Files.readAllBytes(jar);
    }

    PluginUpdateRecord record() throws IOException {
        return records.read();
    }

    static PluginUpdateTarget install(ReleaseVersion version) {
        return new PluginUpdateTarget(version, true, 0);
    }

    static PluginUpdateTarget install(ReleaseVersion version, long attempt) {
        return new PluginUpdateTarget(version, true, attempt);
    }

    static PluginUpdateTarget prepare(ReleaseVersion version) {
        return new PluginUpdateTarget(version, false, 0);
    }

    static void await(String what, BooleanSupplier condition) {
        long start = System.nanoTime();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() - start > WAIT_NANOS) throw new AssertionError("Still waiting for " + what);
            try {
                Thread.sleep(5);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for " + what, interrupted);
            }
        }
    }

    @Override
    public void close() {
        mirror.close();
    }
}
