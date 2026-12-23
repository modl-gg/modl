package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketMediaRepository.OpenReport;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.ReportTicketCreated;
import gg.modl.backend.ticket.service.TicketMediaAttached;
import gg.modl.backend.transcription.job.ClipTranscribed;
import gg.modl.backend.transcription.job.ReportTranscriptionTrigger;
import gg.modl.backend.voice.service.VoiceClipCompleted;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportAnalysisScheduler {
    static final Duration SWEEP_WINDOW = Duration.ofHours(1);
    static final int SWEEP_PAGE = 100;
    static final int SWEEP_MAX_PAGES = 10;

    private final AITicketAnalysisService analysis;
    private final ReportTranscriptionTrigger transcription;
    private final InstanceContext instanceContext;
    private final TicketRepository tickets;
    private final TicketMediaRepository ticketMedia;
    private final ScheduledDatabaseJobs scheduled;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final AtomicReference<OpenReport> swept = new AtomicReference<>();

    @EventListener
    public void reportCreated(ReportTicketCreated created) {
        reportChanged(created.ticketId());
    }

    @EventListener
    public void mediaAttached(TicketMediaAttached attached) {
        if (attached.kinds().contains(MediaKind.VOICE)) {
            reportChanged(attached.ticketId());
        }
    }

    @EventListener
    public void clipCompleted(VoiceClipCompleted completed) {
        ticketsOf(completed.clipId()).forEach(this::reportChanged);
    }

    @EventListener
    public void clipTranscribed(ClipTranscribed transcribed) {
        Server server = instanceContext.instance();
        ticketsOf(transcribed.clipId()).forEach(ticketId -> analysis.analyzeTicketAsync(server, ticketId));
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT2M")
    public void sweepVoiceDeadlines() {
        scheduled.run("voice report analysis deadlines", this::sweep);
    }

    void sweep() {
        Instant due = clock.instant().minus(AnalysisRound.VOICE_WAIT);
        OpenReport floor = OpenReport.startingAt(due.minus(SWEEP_WINDOW));
        OpenReport previous = swept.get();
        OpenReport cursor = previous == null || previous.compareTo(floor) < 0 ? floor : previous;
        Server server = instanceContext.instance();
        for (int page = 0; page < SWEEP_MAX_PAGES; page++) {
            OpenReport after = cursor;
            List<OpenReport> waiting = unitOfWork.read(() -> ticketMedia.findOpenChatReportsWithoutAnalysis(MediaKind.VOICE, after, due,
                SWEEP_PAGE));
            waiting.forEach(report -> analysis.analyzeTicketAsync(server, report.id()));
            if (waiting.size() < SWEEP_PAGE) {
                swept.set(OpenReport.startingAt(due));
                return;
            }
            cursor = waiting.getLast();
        }
        swept.set(cursor);
    }

    private void reportChanged(String ticketId) {
        Server server = instanceContext.instance();
        Optional<Ticket> ticket = unitOfWork.read(() -> tickets.findById(ticketId));
        ticket.ifPresent(found -> transcription.reportChanged(server, found));
        analysis.analyzeTicketAsync(server, ticketId);
    }

    private Set<String> ticketsOf(String clipId) {
        return new TreeSet<>(unitOfWork.read(() -> ticketMedia.ticketIdsByMediaId(MediaKind.VOICE, List.of(clipId)))
            .getOrDefault(clipId, Set.of()));
    }
}
