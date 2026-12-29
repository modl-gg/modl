package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.media.TicketMediaAttached;
import gg.modl.backend.ticket.media.TicketMediaDetached;
import gg.modl.backend.ticket.repository.OpenReport;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.ReportTicketCreated;
import gg.modl.backend.transcription.job.ClipTranscribed;
import gg.modl.backend.voice.service.VoiceClipSettled;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportAnalysisScheduler {
    static final Duration SWEEP_WINDOW = Duration.ofHours(1);
    static final int SWEEP_PAGE = 100;
    static final int MAX_RETRIES_PER_SWEEP = 8;

    private final AITicketAnalysisService analysis;
    private final ReportFollowUp followUp;
    private final InstanceContext instanceContext;
    private final TicketRepository tickets;
    private final ReportAnalysisAttempts attempts;
    private final ScheduledDatabaseJobs scheduled;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    @EventListener
    public void reportCreated(ReportTicketCreated created) {
        followUp.reportChanged(created.ticketId());
    }

    @EventListener
    public void mediaAttached(TicketMediaAttached attached) {
        if (attached.kinds().contains(MediaKind.VOICE)) {
            followUp.reportChanged(attached.ticketId());
        }
    }

    @EventListener
    public void mediaDetached(TicketMediaDetached detached) {
        if (detached.kind() == MediaKind.VOICE) {
            followUp.clipsDetached(detached.ticketIds());
        }
    }

    @EventListener
    public void clipSettled(VoiceClipSettled settled) {
        followUp.clipSettled(settled.clipId());
    }

    @EventListener
    public void clipTranscribed(ClipTranscribed transcribed) {
        followUp.clipTranscribed(transcribed.clipId());
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT2M")
    public void sweepUnanalysedReports() {
        scheduled.run("open reports without an analysis", this::sweep);
    }

    void sweep() {
        Server server = instanceContext.instance();
        if (!analysis.acceptsWork(server)) {
            return;
        }
        Instant due = clock.instant().minus(AnalysisRound.VOICE_WAIT);
        OpenReport after = OpenReport.startingAt(due.minus(SWEEP_WINDOW));
        int retried = 0;
        List<OpenReport> page;
        do {
            page = openReports(after, due);
            for (OpenReport report : page) {
                if (!attempts.mayTry(report.id())) {
                    continue;
                }
                analysis.retryAsync(server, report.id());
                retried++;
                if (retried == MAX_RETRIES_PER_SWEEP) {
                    return;
                }
            }
            after = page.isEmpty() ? after : page.getLast();
        } while (page.size() == SWEEP_PAGE);
    }

    private List<OpenReport> openReports(OpenReport after, Instant due) {
        return unitOfWork.read(() -> tickets.findOpenReportsWithoutAnalysis(after, due, SWEEP_PAGE));
    }
}
