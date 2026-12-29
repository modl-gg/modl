package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.ReleaseSource;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

final class UpdatePreparation {
    private static final long SPARE_BYTES = 32L * 1024 * 1024;

    private final ReleaseVersion running;
    private final UpdateSite site;
    private final Path directory;
    private final ReleaseJars releases;
    private final ServerJar jar;
    private final PreparedUpdate prepared;
    private final UpdateReporter reporter;
    private final BooleanSupplier stopping;

    UpdatePreparation(ReleaseVersion running, UpdateSite site, Path directory, ReleaseJars releases, ServerJar jar,
                      PreparedUpdate prepared, UpdateReporter reporter, BooleanSupplier stopping) {
        this.running = running;
        this.site = site;
        this.directory = directory;
        this.releases = releases;
        this.jar = jar;
        this.prepared = prepared;
        this.reporter = reporter;
        this.stopping = stopping;
    }

    JarFileToPlace prepare(PluginUpdateTarget wanted, SelfUpdateSettings chosen, HostedPanel panel)
            throws SelfUpdateException, IOException {
        ReleaseVersion next = wanted.version();
        if (!releases.signedUpdatesOnly()) {
            throw new SelfUpdateException(PluginUpdateProblem.UNSIGNED_BUILD, "this modl was built without the keys that prove a"
                    + " release is real, so replace the file by hand");
        }
        RunningJar current = jar.requireReplaceable();
        PluginUpdateReport reported = reporter.current();
        if (!reported.status().prepared() || !reported.version().equals(next)) {
            reporter.report(PluginUpdateReport.of(PluginUpdateStatus.DOWNLOADING, next));
        }
        ReleaseSource source = sourceOf(chosen);
        SignedRelease release = releases.release(next, source);
        panel.requireUpdatable(release);
        prepared.open(wanted);
        DiskProblem.requireFree(directory, releases.bytesToWrite(release) + current.size() + SPARE_BYTES);
        JarFileToPlace downloaded = releases.jar(release, source);
        ServerRequirements.requireMetBy(site, release, downloaded.getFile());
        jar.keepCopyOf(current, running);
        if (!next.compatibleWith(running)) panel.prepare(next, stopping);
        return downloaded;
    }

    private static ReleaseSource sourceOf(SelfUpdateSettings chosen) throws SelfUpdateException {
        try {
            return chosen.source();
        } catch (EmbeddedServerException invalid) {
            throw new SelfUpdateException(PluginUpdateProblem.DOWNLOAD_FAILED, Throwables.describe(invalid), invalid);
        }
    }
}
