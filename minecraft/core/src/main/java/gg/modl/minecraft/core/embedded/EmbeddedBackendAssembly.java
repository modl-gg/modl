package gg.modl.minecraft.core.embedded;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.logging.Logger;
import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.payload.DebugLogAdapter;
import gg.modl.minecraft.core.embedded.payload.MavenCentralDownloader;
import gg.modl.minecraft.core.embedded.payload.PayloadArchives;
import gg.modl.minecraft.core.embedded.payload.ServerLibraryDownloader;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.selfupdate.OpenSelfUpdate;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class EmbeddedBackendAssembly implements PanelLauncher {
    private final EmbeddedSettings settings;
    private final EmbeddedServerPaths paths;
    private final Map<String, String> forwardedSwitches;
    private final LongSupplier nanoClock;
    private final LockHeartbeat heartbeat = new LockHeartbeat();
    private final StartupProgress progress;
    private final ReleaseArtifacts artifacts;
    private final StartJournal journal;
    private final OwnedDirectories directories;
    private final EmbeddedUpdateSupervisor updates;
    private final String internalApiKey = EmbeddedServerHost.newInternalApiKey();
    private final String configPath;
    private final PluginLogger logger;

    EmbeddedBackendAssembly(EmbeddedSettings settings, EmbeddedServerPaths paths, ClassLoader pluginLoader,
                            Map<String, String> forwardedSwitches, ReleaseKeys keys, ServerLibraryDownloader libraries,
                            Supplier<Set<ReleaseVersion>> heldVersions, LongSupplier nanoClock, String configPath, PluginLogger logger) {
        this.settings = settings;
        this.paths = paths;
        this.forwardedSwitches = forwardedSwitches;
        this.nanoClock = nanoClock;
        this.progress = new StartupProgress(nanoClock, heartbeat);
        this.configPath = configPath;
        this.logger = logger;
        UpdateFiles files = new UpdateFiles(paths.getDataDirectory());
        this.directories = OwnedDirectories.forPaths(paths, files, heldVersions, logger);
        PayloadArchives archives = new PayloadArchives(directories, libraries, files.runDirectory(), logger);
        ReleaseDownloads downloads = new ReleaseDownloads(paths.getServerDirectory(), forwardedSwitches,
                new ArtifactDownloader(new Logger(new DebugLogAdapter(logger))), nanoClock, progress::advance, configPath, logger);
        this.artifacts = new ReleaseArtifacts(pluginLoader, paths.getServerDirectory(), files, ReleaseTrust.of(keys, files), downloads,
                archives, logger);
        this.journal = new StartJournal(files, Clock.systemUTC(), logger);
        this.updates = new EmbeddedUpdateSupervisor(artifacts, journal, nanoClock, logger);
    }

    public static EmbeddedBackendAssembly forPlugin(EmbeddedSettings settings, Path dataFolder, String configPath, PluginLogger logger) {
        Map<String, String> forwardedSwitches = ForwardedSwitches.forwarded(PluginConfiguration.updateChecksEnabled(dataFolder, logger),
                settings.getDownloadUrl());
        return new EmbeddedBackendAssembly(settings, EmbeddedServerPaths.forPluginDataFolder(dataFolder),
                EmbeddedBackendAssembly.class.getClassLoader(), forwardedSwitches, ReleaseKeys.bundled(),
                MavenCentralDownloader.create(logger), () -> OpenSelfUpdate.versionsIn(dataFolder), System::nanoTime, configPath, logger);
    }

    @Override
    public CompletableFuture<EmbeddedServerHandle> launch(PanelRestarts restarts) {
        return host(restarts).start();
    }

    @Override
    public void recordStall(String reason) {
        journal.recordStall(reason);
    }

    @Override
    public void shutdown() {
        updates.shutdown();
    }

    @Override
    public HostedPanel hostedPanel() {
        return new EmbeddedHostedPanel(artifacts, journal, updates);
    }

    public StartupProgress progress() {
        return progress;
    }

    @Override
    public boolean updating() {
        return updates.preparing();
    }

    public boolean launchTouchesUpdate() {
        return journal.launchTouchesUpdate();
    }

    public Path serverLog() {
        return paths.serverLog();
    }

    EmbeddedServerHost host(PanelRestarts restarts) {
        return hostBuilder(restarts).build();
    }

    EmbeddedServerHost.EmbeddedServerHostBuilder hostBuilder(PanelRestarts restarts) {
        return EmbeddedServerHost.builder()
                .settings(settings)
                .paths(paths)
                .artifacts(artifacts)
                .journal(journal)
                .directories(directories)
                .updates(updates)
                .restarts(restarts)
                .internalApiKey(internalApiKey)
                .forwardedSwitches(forwardedSwitches)
                .nanoClock(nanoClock)
                .progress(progress)
                .heartbeat(heartbeat)
                .configPath(configPath)
                .logger(logger);
    }
}
