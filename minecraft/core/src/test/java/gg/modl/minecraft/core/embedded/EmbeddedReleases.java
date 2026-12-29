package gg.modl.minecraft.core.embedded;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.download.RetryPolicy;
import com.alessiodp.libby.logging.Logger;
import gg.modl.minecraft.core.PluginJarLayout;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.payload.DebugLogAdapter;
import gg.modl.minecraft.core.embedded.payload.EmbeddedPayloadLayout;
import gg.modl.minecraft.core.embedded.payload.MavenCentralDownloader;
import gg.modl.minecraft.core.embedded.payload.PayloadArchives;
import gg.modl.minecraft.core.embedded.payload.PayloadBuilder;
import gg.modl.minecraft.core.embedded.payload.ServerLibraryDownloader;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.TestReleases;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.KeyRevocations;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.ReleaseManifestWriter;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.UnaryOperator;

final class EmbeddedReleases implements AutoCloseable {
    static final ReleaseVersion PLUGIN = ReleaseVersion.parse("3.0.0");
    static final ReleaseVersion PATCH = ReleaseVersion.parse("3.0.1");
    static final ReleaseVersion NEXT_PATCH = ReleaseVersion.parse("3.0.2");
    static final ReleaseVersion MINOR = ReleaseVersion.parse("3.1.0");
    static final String TRANSACTION = "transaction-1";
    static final String CONFIG_PATH = "plugins/modl/connection.yml";
    private static final Instant CREATED = Instant.parse("2026-12-01T12:00:00Z");

    private final Path work;
    private final EmbeddedServerPaths paths;
    private final PluginLogger logger;
    private final TestReleases signer = TestReleases.create();
    private final TestReleases recovery = TestReleases.create();
    private final UpdateFiles files;
    private final byte[] baseArchive;
    private final URLClassLoader pluginJar;

    EmbeddedReleases(Path work, EmbeddedServerPaths paths, PluginLogger logger) throws IOException {
        this(work, paths, logger, UnaryOperator.identity());
    }

    EmbeddedReleases(Path work, EmbeddedServerPaths paths, PluginLogger logger, UnaryOperator<PayloadBuilder> baseLibraries)
            throws IOException {
        this.work = work;
        this.paths = paths;
        this.logger = logger;
        this.files = new UpdateFiles(paths.getDataDirectory());
        this.baseArchive = Files.readAllBytes(zip(PLUGIN, PLUGIN, work.resolve("archives").resolve(archiveName(PLUGIN)),
                baseLibraries));
        this.pluginJar = pinnedJar(work.resolve("plugin-jar"), baseArchive);
    }

    static String archiveName(ReleaseVersion version) {
        return ArtifactKind.EMBEDDED.fileName(version);
    }

    static String patchLibrary(ReleaseVersion version) {
        return "patch-" + version + ".jar";
    }

    static String artifactOf(ReleaseVersion version) {
        return UpdateFiles.VERSIONS + "/" + version + "/" + archiveName(version);
    }

    static UpdateTransaction update(ReleaseVersion from, ReleaseVersion to) {
        return UpdateTransaction.builder(TRANSACTION, TransactionKind.EMBEDDED, from, to, CREATED)
                .fromArtifact(from.equals(PLUGIN) ? null : artifactOf(from))
                .toArtifact(artifactOf(to))
                .build();
    }

    UpdateFiles files() {
        return files;
    }

    EmbeddedServerPaths paths() {
        return paths;
    }

    byte[] baseArchive() {
        return baseArchive;
    }

    ReleaseKeys keys() {
        return TestReleases.keys(signer, recovery);
    }

    void revokeTheSigner() throws IOException {
        files.recordRevokedKeys(KeyRevocations.of(Collections.singletonMap(signer.keyId(), Collections.singleton(recovery.keyId()))));
    }

    Path dropInBase() throws IOException {
        Files.createDirectories(paths.getServerDirectory());
        return Files.write(paths.getServerDirectory().resolve(archiveName(PLUGIN)), baseArchive);
    }

    Path publish(ReleaseVersion version) throws IOException {
        return publish(version, version);
    }

    Path publish(ReleaseVersion version, ReleaseVersion contents) throws IOException {
        Path zip = zip(version, contents, files.versionDirectory(version).resolve(archiveName(version)), UnaryOperator.identity());
        Files.write(files.envelope(version), envelope(version, Files.readAllBytes(zip)));
        return zip;
    }

    byte[] envelope(ReleaseVersion version, byte[] archive) {
        Map<ArtifactKind, byte[]> contents = new EnumMap<>(ArtifactKind.class);
        contents.put(ArtifactKind.EMBEDDED, archive);
        return signer.envelope(TestReleases.manifest(version.toString(), contents));
    }

    SignedRelease signed(ReleaseManifestWriter manifest) throws ReleaseVerificationException {
        return SignedRelease.verify(signer.envelope(manifest), keys());
    }

    void mirror(ReleaseMirrorFixture mirror, ReleaseVersion version) throws IOException {
        Path zip = files.versionDirectory(version).resolve(archiveName(version));
        mirror.publish(version.toString(), archiveName(version), Files.readAllBytes(zip));
        mirror.publish(version.toString(), SignedRelease.ENVELOPE_FILE, Files.readAllBytes(files.envelope(version)));
    }

    ReleaseArtifacts artifacts(ReleaseKeys keys, Map<String, String> forwardedSwitches) {
        OwnedDirectories directories = OwnedDirectories.forPaths(paths, files, Collections::emptySet, logger);
        return artifacts(keys, forwardedSwitches, directories, new StartupProgress(System::nanoTime, () -> { }));
    }

    ReleaseArtifacts artifacts(ReleaseKeys keys, Map<String, String> forwardedSwitches, OwnedDirectories directories,
                               StartupProgress progress) {
        PayloadArchives archives = new PayloadArchives(directories, MavenCentralDownloader.create(logger), files.runDirectory(), logger);
        ReleaseDownloads downloads = new ReleaseDownloads(paths.getServerDirectory(), forwardedSwitches,
                new ArtifactDownloader(new Logger(new DebugLogAdapter(logger)), RetryPolicy.of(1, 0)), progress::nowNanos, progress::advance, CONFIG_PATH,
                logger);
        return new ReleaseArtifacts(pluginJar, paths.getServerDirectory(), files, ReleaseTrust.of(keys, files), downloads, archives,
                logger);
    }

    EmbeddedBackendAssembly assembly(EmbeddedSettings settings) {
        return assembly(settings, Collections.<String, String>emptyMap());
    }

    EmbeddedBackendAssembly assembly(EmbeddedSettings settings, Map<String, String> forwardedSwitches) {
        return assembly(settings, forwardedSwitches, keys(), MavenCentralDownloader.create(logger));
    }

    EmbeddedBackendAssembly assembly(EmbeddedSettings settings, Map<String, String> forwardedSwitches, ReleaseKeys keys,
                                     ServerLibraryDownloader libraries) {
        return new EmbeddedBackendAssembly(settings, paths, pluginJar, forwardedSwitches, keys, libraries, Collections::emptySet,
                System::nanoTime, CONFIG_PATH, logger);
    }

    @Override
    public void close() throws IOException {
        pluginJar.close();
    }

    private Path zip(ReleaseVersion version, ReleaseVersion contents, Path target, UnaryOperator<PayloadBuilder> libraries)
            throws IOException {
        Path directory = work.resolve("payload-" + version + "-" + contents);
        libraries.apply(FakeServerPayload.builder(directory)
                .packed(patchLibrary(contents), contents.toString().getBytes(StandardCharsets.UTF_8)))
                .write();
        Files.write(directory.resolve(EmbeddedPayloadLayout.VERSION_FILE), (contents + "\n").getBytes(StandardCharsets.UTF_8));
        return PayloadZips.zip(directory, target);
    }

    private static URLClassLoader pinnedJar(Path jar, byte[] archive) throws IOException {
        Path pin = jar.resolve(PluginJarLayout.EMBEDDED_PAYLOAD_PIN);
        Files.createDirectories(pin.getParent());
        Files.write(pin, (PayloadPin.HEADER + "\nversion " + PLUGIN + "\nsha256 " + PayloadBuilder.sha256(archive) + "\nsize "
                + archive.length + "\n").getBytes(StandardCharsets.UTF_8));
        return new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
    }
}
