package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

final class ServerJar {
    private final UpdateSite site;
    private final UpdateFiles files;
    private final KeptJars kept;
    private final boolean windows;
    private final PluginLogger logger;
    private @Nullable RunningJar jar;
    private @Nullable JarSwap swap;
    private @Nullable SelfUpdateException problem;
    private @Nullable JarFileToPlace armed;

    ServerJar(UpdateSite site, UpdateFiles files, boolean windows, PluginLogger logger) {
        this.site = site;
        this.files = files;
        this.kept = new KeptJars(files, site.artifact());
        this.windows = windows;
        this.logger = logger;
    }

    void locate() {
        try {
            RunningJar located = RunningJar.at(site.runningJar());
            jar = located;
            swap = site.usesUpdateFolder() ? new UpdateFolderSwap(located, site.updateFolder()) : new StopSwap(located, windows);
        } catch (SelfUpdateException unknown) {
            problem = unknown;
        }
    }

    boolean mustStayAsItIs() {
        return site.reloading() || isReplacedByHand();
    }

    private boolean isReplacedByHand() {
        RunningJar located = jar;
        return located != null && !located.unchanged();
    }

    RunningJar requireReplaceable() throws SelfUpdateException {
        RunningJar located = jar;
        if (located == null) throw unknownJar();
        requireSwap().requirePossible();
        return located;
    }

    boolean isReplacedByTheServer() throws SelfUpdateException {
        return requireSwap().appliedByTheServer();
    }

    void handToTheServer(JarFileToPlace next) throws SelfUpdateException {
        requireSwap().place(next.getFile(), next.getSha256());
    }

    void arm(JarFileToPlace next) {
        armed = next;
    }

    void replaceNow(JarFileToPlace next) throws SelfUpdateException {
        JarSwap swapping = requireSwap();
        swapping.requirePossible();
        swapping.place(next.getFile(), next.getSha256());
    }

    Optional<JarFileToPlace> armed() {
        return Optional.ofNullable(armed);
    }

    void disarm() {
        armed = null;
    }

    void withdraw(ReleaseVersion version) {
        disarm();
        JarSwap swapping = swap;
        Optional<JarFileToPlace> file = kept.find(version);
        if (swapping != null && file.isPresent()) swapping.withdraw(file.get().getSha256());
    }

    void keepCopyOf(RunningJar running, ReleaseVersion version) throws SelfUpdateException {
        kept.keep(running, version);
    }

    Optional<JarFileToPlace> copyOf(ReleaseVersion version) {
        return kept.find(version);
    }

    void tidy(PluginUpdateRecord record) {
        List<Path> remaining = files.deleteVersionsExcept(record.versionsInUse());
        if (!remaining.isEmpty()) logger.debug("modl could not remove the update files in " + remaining);
        JarSwap swapping = swap;
        if (swapping != null) swapping.removeLeftovers();
    }

    private JarSwap requireSwap() throws SelfUpdateException {
        JarSwap known = swap;
        if (known == null) throw unknownJar();
        return known;
    }

    private SelfUpdateException unknownJar() {
        SelfUpdateException unknown = problem;
        return unknown != null ? unknown : SelfUpdateException.withoutJar();
    }
}
