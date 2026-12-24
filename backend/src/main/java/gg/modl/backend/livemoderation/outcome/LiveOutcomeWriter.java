package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.service.AiAnalysisWriter;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.budget.UsageWindowEnds;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.AutomodTicketRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.player.dto.request.CreatePunishmentRequest;
import gg.modl.backend.player.repository.PlayerPunishmentLock;
import gg.modl.backend.player.service.PunishmentDurationCap;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.player.service.PunishmentLifecycleService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.service.TicketInserter;
import gg.modl.backend.ticket.service.TicketPanelInvalidation;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.service.TicketEvidenceService.MediaRef;
import gg.modl.backend.ticket.service.TicketEvidenceService;
import java.util.Objects;

@Component
@Slf4j
public class LiveOutcomeWriter {
    public static final int MAX_EPISODES_PER_TICKET = 50;
    static final String SUBJECT_PREFIX = "Automod: ";

    private final AutomodEpisodeRepository episodes;
    private final TicketInserter ticketInserter;
    private final TicketEvidenceService ticketEvidence;
    private final PunishmentLifecycleService punishments;
    private final PlayerPunishmentLock playerLock;
    private final TicketPanelInvalidation panelInvalidation;
    private final InstanceContext instanceContext;
    private final AutomodDigest digest;
    private final LiveModerationNotices notices;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public LiveOutcomeWriter(AutomodEpisodeRepository episodes, TicketInserter ticketInserter, TicketEvidenceService ticketEvidence,
                             PunishmentLifecycleService punishments, PlayerPunishmentLock playerLock, TicketPanelInvalidation panelInvalidation, InstanceContext instanceContext,
                             AutomodDigest digest, LiveModerationNotices notices, UnitOfWork unitOfWork, Clock clock) {
        this.episodes = episodes;
        this.ticketInserter = ticketInserter;
        this.ticketEvidence = ticketEvidence;
        this.punishments = punishments;
        this.playerLock = playerLock;
        this.panelInvalidation = panelInvalidation;
        this.instanceContext = instanceContext;
        this.digest = digest;
        this.notices = notices;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public EpisodeWrite record(EpisodeDraft draft, int ticketsPerDay) {
        Server server = instanceContext.instance();
        EpisodeWrite written;
        try {
            written = unitOfWork.write(() -> store(server, draft, ticketsPerDay));
        } catch (BaseApplicationException refused) {
            if (draft.act() == null) {
                throw refused;
            }
            log.info("The automated live moderation action for player {} was refused ({}); keeping the episode for review",
                draft.playerId(), refused.getMachineCode());
            written = unitOfWork.write(() -> store(server, draft.withoutAction(), ticketsPerDay));
        }
        if (written.result() == EpisodeWrite.Result.TICKET_LIMIT) {
            notices.ticketLimit(ticketsPerDay);
        }
        return written;
    }

    private EpisodeWrite store(Server server, EpisodeDraft draft, int ticketsPerDay) {
        Instant now = clock.instant();
        playerLock.lock(draft.playerId());
        String ticketId;
        boolean created = false;
        AutomodTicketRow open = episodes.findOpenTicket(draft.playerId(), draft.outcomeTarget()).orElse(null);
        if (open == null) {
            if (episodes.countTicketsOpenedSince(UsageWindowEnds.startOfDay(now)) >= ticketsPerDay) {
                return EpisodeWrite.refused(EpisodeWrite.Result.TICKET_LIMIT);
            }
            Ticket ticket = ticketInserter.insertNew(server, AutomodTickets.categoryOf(draft.source()).getTicketPrefix(), automodTicket(draft, now));
            ticketId = ticket.getId();
            episodes.insertTicket(new AutomodTicketRow(ticketId, draft.playerId(), draft.outcomeTarget(), now, now, 0, 0));
            created = true;
        } else {
            ticketId = open.ticketId();
        }
        if (!episodes.admitEpisode(ticketId, MAX_EPISODES_PER_TICKET, now)) {
            return EpisodeWrite.refused(EpisodeWrite.Result.EPISODE_LIMIT);
        }
        String punishmentId = draft.act() == null ? null : mute(server, draft, ticketId);
        String episodeId = EntityIds.next();
        episodes.insertEpisode(new AutomodEpisodeRow(episodeId, ticketId, draft.playerId(), draft.outcomeTarget(), draft.source(), now,
            draft.evidence(), draft.verdict(), EpisodeDecision.PENDING, null, null, punishmentId, draft.fingerprint()));
        attachSpokenEvidence(ticketId, draft);
        panelInvalidation.afterCommit(server, ticketId);
        String target = draft.outcomeTarget();
        unitOfWork.afterCommit(() -> digest.episodeRecorded(target));
        return new EpisodeWrite(EpisodeWrite.Result.WRITTEN, ticketId, episodeId, punishmentId, created);
    }

    private void attachSpokenEvidence(String ticketId, EpisodeDraft draft) {
        draft.evidence().stream()
            .map(EpisodeEvidence::spoken)
            .filter(Objects::nonNull)
            .map(EpisodeEvidence.SpokenQuote::clipId)
            .distinct()
            .forEach(clipId -> ticketEvidence.linkRequestedCapture(ticketId, new MediaRef(MediaKind.VOICE, clipId)));
    }

    private String mute(Server server, EpisodeDraft draft, String ticketId) {
        EpisodeDraft.AutomatedMute act = draft.act();
        if (act == null) {
            throw new IllegalStateException("No automated mute requested");
        }
        PunishmentIssuer issuer = PunishmentIssuer.automated(AiAnalysisWriter.AI_MODERATOR);
        return punishments.createAiPunishment(server, UUID.fromString(draft.minecraftUuid()), new CreatePunishmentRequest(
            issuer.name(), issuer.id(), issuer.kind(), act.typeOrdinal(), null, null, List.of(ticketId), act.severity(), null, null,
            act.reason(), null), PunishmentDurationCap.atMost(Duration.ofMinutes(act.minutes())));
    }

    private static Ticket automodTicket(EpisodeDraft draft, Instant now) {
        return Ticket.builder()
            .type(AutomodTickets.categoryOf(draft.source()))
            .subject(SUBJECT_PREFIX + draft.username())
            .status(TicketStatus.OPEN)
            .creatorName(AutomodTickets.CREATOR)
            .reportedPlayer(draft.username())
            .reportedPlayerUuid(draft.minecraftUuid())
            .tags(new ArrayList<>())
            .replies(new ArrayList<>())
            .notes(new ArrayList<>())
            .priority(TicketPriority.NORMAL)
            .locked(false)
            .created(now)
            .updatedAt(now)
            .build();
    }
}
