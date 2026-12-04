package gg.modl.backend.hostedimport.job;

import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.ImportTally;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.CountedUnits;
import gg.modl.backend.instance.PublicUrls;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ImportNotices {
    private static final String IMPORT_PAGE = "/import";

    private final OperatorNotice notice;
    private final PublicUrls publicUrls;

    public void started() {
        notice.publish("Importing data from modl.gg. Bans and mutes take effect as they are imported.");
    }

    public void resumedAfterRestart() {
        notice.publish("Resuming the import from modl.gg after a restart.");
    }

    void waiting(ImportReason reason, Duration limit) {
        notice.publish("The import from modl.gg is waiting: {}. modl keeps trying for up to {}.",
            reason.pauseSentence().orElseThrow(), CountedUnits.describe(limit.toMinutes(), "minute"));
    }

    void paused(ImportJob paused) {
        String cause = Optional.ofNullable(paused.reason()).flatMap(ImportReason::pauseSentence).orElseThrow();
        notice.publish("The import from modl.gg paused: {}. Open {} to {}.", cause, page(), nextStep(paused));
    }

    void finished(ImportTally tally) {
        notice.publish("The import from modl.gg finished: {}, {}, {}, and {}. See the report at {}.",
            imported(tally, ImportSubject.PLAYERS, "player"),
            imported(tally, ImportSubject.PUNISHMENTS, "punishment"),
            imported(tally, ImportSubject.TICKETS, "ticket"),
            imported(tally, ImportSubject.FILES, "file"),
            page());
    }

    private static String imported(ImportTally tally, ImportSubject subject, String unit) {
        return CountedUnits.describe(tally.count(subject).imported(), unit);
    }

    private static String nextStep(ImportJob paused) {
        if (paused.canResume()) {
            return "resume it";
        }
        return paused.canFinish() ? "finish it with the imported data" : "abandon it";
    }

    private String page() {
        return (publicUrls.knownOrigin().isPresent() ? publicUrls.setupPage() : publicUrls.hostNeutralSetupPage()) + IMPORT_PAGE;
    }
}
