package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.service.AiAnalysisWriter;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.service.ReportCloser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AutomodTicketCloser {
    static final Duration IDLE = Duration.ofDays(14);
    static final int BATCH = 100;
    static final String CLOSE_REPLY = "Closed after 14 days without new episodes or a review.";

    private final AutomodEpisodeRepository episodes;
    private final ReportCloser closer;
    private final InstanceContext instanceContext;
    private final ScheduledDatabaseJobs jobs;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public AutomodTicketCloser(AutomodEpisodeRepository episodes, ReportCloser closer, InstanceContext instanceContext,
                               ScheduledDatabaseJobs jobs, UnitOfWork unitOfWork, Clock clock) {
        this.episodes = episodes;
        this.closer = closer;
        this.instanceContext = instanceContext;
        this.jobs = jobs;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT15M")
    public void sweep() {
        jobs.run("automod ticket cleanup", this::closeIdleAndSettleClosed);
    }

    void closeIdleAndSettleClosed() {
        Instant now = clock.instant();
        List<String> idle = unitOfWork.read(() -> episodes.findIdleOpenTickets(now.minus(IDLE), BATCH));
        for (String ticketId : idle) {
            unitOfWork.write(() -> {
                closer.closeForAction(instanceContext.instance(), ticketId,
                    TicketMessages.systemReply(TicketAuthor.automated(AiAnalysisWriter.AI_MODERATOR), CLOSE_REPLY, "Close", now));
                episodes.markUnreviewedWithoutAction(ticketId, now);
                return null;
            });
        }
        List<String> closed = unitOfWork.read(() -> episodes.findClosedTicketsWithPendingEpisodesWithoutAction(BATCH));
        for (String ticketId : closed) {
            unitOfWork.write(() -> episodes.markUnreviewedWithoutAction(ticketId, now));
        }
    }
}
