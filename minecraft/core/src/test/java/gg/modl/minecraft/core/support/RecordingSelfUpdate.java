package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.version.VersionCompatibility;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

public final class RecordingSelfUpdate implements SelfUpdate {
    public static final String BEGIN = "begin";
    public static final String CONFIGURED = "configured";
    public static final String CONNECTED = "connected";
    public static final String REFUSED = "refused";
    public static final String UNREACHABLE = "unreachable";
    public static final String LINK_LOST = "link lost";
    public static final String SHUT_DOWN = "shut down";

    private final List<String> steps = new CopyOnWriteArrayList<>();
    private final List<StartupFailure> failures = new CopyOnWriteArrayList<>();
    private final List<PluginUpdateTarget> targets = new CopyOnWriteArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile @Nullable StartupFailure returning;
    private volatile @Nullable String remedy;
    private volatile PluginUpdateReport report = SelfUpdate.NONE.report();

    public List<String> steps() {
        return steps;
    }

    public List<StartupFailure> failures() {
        return failures;
    }

    public List<PluginUpdateTarget> targets() {
        return targets;
    }

    public void returnsAtOnce(StartupFailure failure) {
        returning = failure;
    }

    public void reports(PluginUpdateReport next, @Nullable String nextRemedy) {
        report = next;
        remedy = nextRemedy;
        listeners.forEach(Runnable::run);
    }

    @Override
    public Optional<StartupFailure> begin() {
        steps.add(BEGIN);
        return Optional.ofNullable(returning);
    }

    @Override
    public void configure(ConnectionConfig config, HostedPanel panel) {
        steps.add(CONFIGURED);
    }

    @Override
    public void connected() {
        steps.add(CONNECTED);
    }

    @Override
    public void refused(VersionCompatibility compatibility) {
        steps.add(REFUSED);
    }

    @Override
    public void unreachable() {
        steps.add(UNREACHABLE);
    }

    @Override
    public void startFailed(StartupFailure failure) {
        failures.add(failure);
    }

    @Override
    public Optional<String> remedyFor(VersionCompatibility compatibility) {
        return Optional.ofNullable(remedy);
    }

    @Override
    public String describe() {
        return SelfUpdate.NONE.describe();
    }

    @Override
    public void shutdown() {
        steps.add(SHUT_DOWN);
    }

    @Override
    public PluginUpdateReport report() {
        return report;
    }

    @Override
    public void answered(PluginUpdateTarget target) {
        targets.add(target);
    }

    @Override
    public void pushed(PluginUpdateTarget target) {
        targets.add(target);
    }

    @Override
    public void linkLost() {
        steps.add(LINK_LOST);
    }

    @Override
    public Runnable onReportChanged(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }
}
