package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.livemoderation.outcome.AgreementRecorder;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.AutomodTicketRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.PunishmentOperationStatus;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.PunishmentModificationAuthorizer;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.service.ReportCloser;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class AutomodEpisodeService {
    public static final String EPISODE_NOT_FOUND = "AUTOMOD_EPISODE_NOT_FOUND";
    public static final String EPISODE_DECIDED = "AUTOMOD_EPISODE_DECIDED";
    public static final String EPISODE_NO_SUGGESTION = "AUTOMOD_EPISODE_NO_SUGGESTION";
    public static final String EPISODE_TYPE_INELIGIBLE = "AUTOMOD_EPISODE_TYPE_INELIGIBLE";
    static final String REVIEWED_REPLY = "Every finding on this ticket was reviewed.";
    static final String DISMISSED_REASON = "AutoMod episode dismissed by staff";

    private final AutomodEpisodeRepository episodes;
    private final AgreementRecorder agreements;
    private final PlayerRepository players;
    private final PlayerPunishmentLock playerLock;
    private final PunishmentLifecycleService punishments;
    private final PunishmentMutationService mutations;
    private final PunishmentRepository punishmentRecords;
    private final PunishmentModificationAuthorizer modificationAuthorizer;
    private final AIModerationSettingsService aiSettings;
    private final AiPunishmentEligibility eligibility;
    private final IssuerNameResolver issuerNames;
    private final TicketChangeAuthorizer changeAuthorizer;
    private final ReportCloser reportCloser;
    private final TicketPanelInvalidation panelInvalidation;
    private final AiDecisions decisions;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public AutomodEpisodeService(AutomodEpisodeRepository episodes, AgreementRecorder agreements, PlayerRepository players,
                                 PlayerPunishmentLock playerLock, PunishmentLifecycleService punishments,
                                 PunishmentMutationService mutations, PunishmentRepository punishmentRecords,
                                 PunishmentModificationAuthorizer modificationAuthorizer, AIModerationSettingsService aiSettings,
                                 AiPunishmentEligibility eligibility, IssuerNameResolver issuerNames,
                                 TicketChangeAuthorizer changeAuthorizer, ReportCloser reportCloser,
                                 TicketPanelInvalidation panelInvalidation, AiDecisions decisions, UnitOfWork unitOfWork, Clock clock) {
        this.episodes = episodes;
        this.agreements = agreements;
        this.players = players;
        this.playerLock = playerLock;
        this.punishments = punishments;
        this.mutations = mutations;
        this.punishmentRecords = punishmentRecords;
        this.modificationAuthorizer = modificationAuthorizer;
        this.aiSettings = aiSettings;
        this.eligibility = eligibility;
        this.issuerNames = issuerNames;
        this.changeAuthorizer = changeAuthorizer;
        this.reportCloser = reportCloser;
        this.panelInvalidation = panelInvalidation;
        this.decisions = decisions;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public AutomodEpisodes list(String ticketId) {
        return unitOfWork.read(() -> {
            int dropped = episodes.findTicket(ticketId).map(AutomodTicketRow::droppedEpisodes).orElse(0);
            return new AutomodEpisodes(episodes.findByTicket(ticketId), dropped);
        });
    }

    public void apply(Server server, String ticketId, String episodeId, String actingEmail) {
        changeAuthorizer.requirePermitted(server, actingEmail, EnumSet.of(TicketChange.STATUS));
        AutomodEpisodeRow episode = unitOfWork.read(() -> requireEpisode(ticketId, episodeId));
        String automated = episode.punishmentId();
        if (automated != null) {
            modificationAuthorizer.requireMayConfirm(server, actingEmail);
            confirm(server, episode, automated, issuerNames.panelIssuer(server, actingEmail));
            return;
        }
        AIAnalysisResult verdict = episode.verdict();
        AIAnalysisResult.SuggestedAction suggestion = verdict == null ? null : verdict.getSuggestedAction();
        if (verdict == null || suggestion == null) {
            throw new ConflictException("This episode has no suggested punishment", EPISODE_NO_SUGGESTION);
        }
        if (!eligibility.accepts(server, aiSettings.getAIModerationSettings(server), suggestion.getPunishmentTypeId(),
            suggestion.getSeverity())) {
            throw new ConflictException("The suggested punishment type is not an enabled AI punishment type", EPISODE_TYPE_INELIGIBLE);
        }
        PunishmentIssuer issuer = issuerNames.panelIssuer(server, actingEmail);
        unitOfWork.write(() -> {
            Player player = lockedPlayer(episode.playerId());
            AutomodEpisodeRow current = requirePending(ticketId, episodeId);
            String punishmentId = punishments.createSuggestedPunishment(server, player.getMinecraftUuid(), actingEmail,
                new CreatePunishmentRequest(issuer.name(), issuer.id(), issuer.kind(), suggestion.getPunishmentTypeId(), null, null,
                    List.of(ticketId), suggestion.getSeverity(), null, null, verdict.getAnalysis(), null));
            decide(current, true, issuer, punishmentId);
            decisions.suggestionDecided(ticketId, punishmentId, AiDecision.APPLIED, issuer);
            closeWhenReviewed(server, ticketId, issuer);
            panelInvalidation.afterCommit(server, ticketId);
            return null;
        });
    }

    public void dismiss(Server server, String ticketId, String episodeId, String actingEmail) {
        changeAuthorizer.requirePermitted(server, actingEmail, EnumSet.of(TicketChange.DETAILS));
        AutomodEpisodeRow episode = unitOfWork.read(() -> requireEpisode(ticketId, episodeId));
        String automated = episode.punishmentId();
        if (automated != null) {
            modificationAuthorizer.requireMayPardon(server, actingEmail);
        }
        PunishmentIssuer issuer = issuerNames.panelIssuer(server, actingEmail);
        unitOfWork.write(() -> {
            if (automated != null) {
                lockedPlayer(episode.playerId());
            }
            AutomodEpisodeRow current = requirePending(ticketId, episodeId);
            boolean pardonDecides = automated != null && pardon(server, automated, issuer);
            decide(current, false, issuer, null);
            if (!pardonDecides) {
                decisions.suggestionDecided(ticketId, automated, AiDecision.DISMISSED, issuer);
            }
            panelInvalidation.afterCommit(server, ticketId);
            return null;
        });
    }

    private void confirm(Server server, AutomodEpisodeRow episode, String automated, PunishmentIssuer issuer) {
        String ticketId = episode.ticketId();
        unitOfWork.write(() -> {
            Player player = lockedPlayer(episode.playerId());
            AutomodEpisodeRow current = requirePending(ticketId, episode.id());
            mutations.confirmAutomated(server, player.getMinecraftUuid(), automated, issuer, null);
            decide(current, true, issuer, null);
            closeWhenReviewed(server, ticketId, issuer);
            panelInvalidation.afterCommit(server, ticketId);
            return null;
        });
    }

    private void decide(AutomodEpisodeRow episode, boolean agreed, PunishmentIssuer issuer, @Nullable String punishmentId) {
        if (!agreements.decideInUnit(episode, agreed, issuer.name(), clock.instant(), punishmentId)) {
            throw alreadyDecided();
        }
    }

    private void closeWhenReviewed(Server server, String ticketId, PunishmentIssuer issuer) {
        if (!episodes.hasPending(ticketId)) {
            reportCloser.closeForAction(server, ticketId,
                TicketMessages.systemReply(TicketAuthor.of(issuer), REVIEWED_REPLY, "Close", clock.instant()));
        }
    }

    private boolean pardon(Server server, String automated, PunishmentIssuer issuer) {
        boolean awaitsConfirmation = punishmentRecords.lockById(automated)
            .map(record -> record.punishment().awaitsConfirmation())
            .orElse(false);
        boolean pardoned = punishments.pardonPunishment(server, automated, issuer.name(), issuer.id(), DISMISSED_REASON, null).status()
            == PunishmentOperationStatus.SUCCESS;
        return pardoned && awaitsConfirmation;
    }

    private Player lockedPlayer(String playerId) {
        Player player = players.findByIds(List.of(playerId)).stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Player not found"));
        playerLock.lock(player.getId());
        return player;
    }

    private AutomodEpisodeRow requireEpisode(String ticketId, String episodeId) {
        return episodes.findEpisode(episodeId)
            .filter(found -> found.ticketId().equals(ticketId))
            .orElseThrow(() -> new ResourceNotFoundException("Episode not found", EPISODE_NOT_FOUND));
    }

    private AutomodEpisodeRow requirePending(String ticketId, String episodeId) {
        AutomodEpisodeRow current = requireEpisode(ticketId, episodeId);
        if (current.decision() != EpisodeDecision.PENDING) {
            throw alreadyDecided();
        }
        return current;
    }

    private static ConflictException alreadyDecided() {
        return new ConflictException("This episode was already decided", EPISODE_DECIDED);
    }
}
