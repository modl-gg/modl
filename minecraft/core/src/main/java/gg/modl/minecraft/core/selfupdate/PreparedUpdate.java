package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.plugin.PluginUpdateStage;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;

final class PreparedUpdate {
    private final ReleaseVersion running;
    private final UpdateJournal journal;
    private final Path journalFile;
    private final ServerJar jar;
    private final SelfUpdateText text;
    private final Clock clock;
    private final PluginLogger logger;

    PreparedUpdate(ReleaseVersion running, UpdateJournal journal, Path journalFile, ServerJar jar, SelfUpdateText text,
                   Clock clock, PluginLogger logger) {
        this.running = running;
        this.journal = journal;
        this.journalFile = journalFile;
        this.jar = jar;
        this.text = text;
        this.clock = clock;
        this.logger = logger;
    }

    void open(PluginUpdateTarget wanted) throws IOException {
        journal.change(record -> {
            PluginUpdate known = record.current();
            if (known == null) return record.with(PluginUpdate.staged(running, wanted, clock.instant()));
            return known.attempt() == wanted.attempt() ? record : record.with(known.forAttempt(wanted.attempt()));
        });
    }

    void arm(JarFileToPlace next) throws SelfUpdateException, IOException {
        if (!jar.isReplacedByTheServer()) {
            jar.arm(next);
            return;
        }
        journal.changeCurrent(update -> update.stage() == PluginUpdateStage.PLACED ? update : update.placed());
        try {
            jar.handToTheServer(next);
        } catch (SelfUpdateException notPlaced) {
            journal.changeCurrent(PluginUpdate::notPlaced);
            throw notPlaced;
        }
    }

    void disarm() throws IOException {
        jar.disarm();
        PluginUpdate prepared = journal.read().current();
        if (prepared == null) return;
        jar.withdraw(prepared.to());
        if (prepared.stage() == PluginUpdateStage.PLACED) journal.changeCurrent(PluginUpdate::notPlaced);
    }

    void drop() throws IOException {
        if (journal.read().current() == null) return;
        disarm();
        journal.change(PluginUpdateRecord::withoutUpdate);
        jar.tidy(PluginUpdateRecord.EMPTY);
    }

    void install(JarFileToPlace next, @Nullable PluginUpdateTarget wanted) {
        try {
            countPlacement();
            jar.replaceNow(next);
        } catch (SelfUpdateException problem) {
            journal.decideCurrent(update -> update.placementFailed(problem.problem(), problem.reason()));
            if (wanted != null) logger.warning(text.blocked(wanted.version(), problem.reason()));
        }
    }

    private void countPlacement() throws SelfUpdateException {
        try {
            journal.changeCurrent(PluginUpdate::placed);
        } catch (IOException unwritable) {
            throw DiskProblem.of(journalFile, unwritable);
        }
    }
}
