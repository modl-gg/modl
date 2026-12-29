package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.plugin.PluginStart;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStage;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.plugin.RefusedPluginVersion;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.time.Clock;
import java.util.Optional;

final class InstalledUpdate {
    private final ReleaseVersion running;
    private final UpdateJournal journal;
    private final ServerJar jar;
    private final WayBack wayBack;
    private final UpdateReporter reporter;
    private final SelfUpdateText text;
    private final Clock clock;
    private final PluginLogger logger;
    private volatile @Nullable PluginUpdate unconfirmed;

    InstalledUpdate(ReleaseVersion running, UpdateJournal journal, ServerJar jar, WayBack wayBack, UpdateReporter reporter,
                    SelfUpdateText text, Clock clock, PluginLogger logger) {
        this.running = running;
        this.journal = journal;
        this.jar = jar;
        this.wayBack = wayBack;
        this.reporter = reporter;
        this.text = text;
        this.clock = clock;
        this.logger = logger;
    }

    @Nullable PluginUpdate unconfirmed() {
        return unconfirmed;
    }

    boolean isUnconfirmed() {
        return unconfirmed != null;
    }

    boolean isReturning() {
        return isReturning(unconfirmed);
    }

    Optional<StartupFailure> began(PluginStart start) {
        RefusedPluginVersion refused = start.record().refused();
        switch (start.event()) {
            case NOTHING_PENDING:
            case WAITING:
            case REPLACED_BY_HAND:
                return Optional.empty();
            case UPDATED:
                unconfirmed = start.record().current();
                return Optional.empty();
            case KEEPS_STOPPING:
                PluginUpdate stopped = start.record().current();
                unconfirmed = stopped;
                return stopped == null ? Optional.<StartupFailure>empty() : returnAtOnce(stopped);
            case RETURNED:
                if (refused != null && refused.problem() != PluginUpdateProblem.WITHDRAWN) {
                    String reason = refused.reason();
                    logger.warning(text.returned(refused.version(), running, reason == null ? "unknown" : reason));
                }
                return Optional.empty();
            case PUT_BACK:
                if (refused != null) logger.warning(text.putBack(refused.version(), running));
                return Optional.empty();
        }
        throw new IllegalStateException("Unhandled start " + start.event());
    }

    void confirm() {
        PluginUpdate installed = unconfirmed;
        if (installed == null) return;
        if (isReturning(installed)) jar.withdraw(installed.from());
        unconfirmed = null;
        jar.tidy(journal.decide(record -> record.accepting(installed, clock.instant())));
        logger.info(text.updated(installed));
    }

    void recordStarted() {
        PluginUpdate installed = unconfirmed;
        if (installed == null || installed.stage() != PluginUpdateStage.STARTING) return;
        unconfirmed = installed.started();
        journal.decideCurrent(update -> update.stage() == PluginUpdateStage.STARTING ? update.started() : update);
    }

    void startFailed(String reason) {
        PluginUpdate failed = unconfirmed;
        if (failed == null || isReturning(failed)) return;
        if (goBack(failed, PluginUpdateProblem.START_FAILED, reason)) logger.warning(text.didNotStart(failed, reason));
    }

    boolean withdraw() {
        PluginUpdate installed = unconfirmed;
        if (installed == null) return false;
        if (isReturning(installed)) return true;
        if (!goBack(installed, PluginUpdateProblem.WITHDRAWN, "the update was cancelled")) return false;
        logger.warning(text.cancelled(installed));
        return true;
    }

    void stayFor(PluginUpdateTarget wanted) throws IOException {
        PluginUpdate installed = unconfirmed;
        if (installed == null || !isReturning(installed) || installed.problem() != PluginUpdateProblem.WITHDRAWN) return;
        jar.withdraw(installed.from());
        unconfirmed = journal.changeCurrent(update -> update.forAttempt(wanted.attempt()).started());
    }

    void stayOnceThePanelMovedOn() {
        PluginUpdate returning = unconfirmed;
        if (returning == null || !isReturning(returning) || wayBack.leadsFrom(returning.to(), returning.from())) return;
        jar.withdraw(returning.from());
        unconfirmed = returning.started();
        journal.decideCurrent(PluginUpdate::started);
        logger.warning(text.staysBecauseOfThePanel(returning));
    }

    void disarm() {
        PluginUpdate installed = unconfirmed;
        if (installed != null && isReturning(installed)) {
            jar.withdraw(installed.from());
        } else {
            jar.disarm();
        }
    }

    boolean putBack(JarFileToPlace previous) {
        PluginUpdate returning = unconfirmed;
        try {
            jar.replaceNow(previous);
            return true;
        } catch (SelfUpdateException impossible) {
            if (returning != null) logger.warning(text.notPutBack(returning.from(), impossible.reason()));
            return false;
        }
    }

    private boolean goBack(PluginUpdate update, PluginUpdateProblem problem, String reason) {
        Optional<JarFileToPlace> previous = jar.copyOf(update.from());
        if (!previous.isPresent() || !wayBack.leadsFrom(update.to(), update.from())) {
            reporter.report(PluginUpdateReport.failed(update.to(), problem));
            return false;
        }
        try {
            boolean replacedByTheServer = jar.isReplacedByTheServer();
            unconfirmed = update.returning(problem, reason);
            journal.decideCurrent(recorded -> recorded.returning(problem, reason));
            jar.arm(previous.get());
            if (replacedByTheServer) {
                jar.handToTheServer(previous.get());
                jar.disarm();
            }
        } catch (SelfUpdateException impossible) {
            logger.warning(text.notPutBack(update.from(), impossible.reason()));
            reporter.report(PluginUpdateReport.failed(update.to(), problem));
            return false;
        }
        reporter.report(PluginUpdateReport.of(PluginUpdateStatus.RESTART, update.from()));
        return true;
    }

    private Optional<StartupFailure> returnAtOnce(PluginUpdate stopped) {
        String reason = text.keptStopping(stopped);
        if (!goBack(stopped, PluginUpdateProblem.START_FAILED, reason)) return Optional.empty();
        Optional<JarFileToPlace> previous = jar.armed();
        if (previous.isPresent() && !putBack(previous.get())) {
            reporter.report(PluginUpdateReport.failed(stopped.to(), PluginUpdateProblem.START_FAILED));
            return Optional.empty();
        }
        jar.disarm();
        return Optional.of(StartupFailure.of(reason, text.returnTo(stopped.from())));
    }

    private static boolean isReturning(@Nullable PluginUpdate installed) {
        return installed != null && installed.stage() == PluginUpdateStage.RETURNING;
    }
}
