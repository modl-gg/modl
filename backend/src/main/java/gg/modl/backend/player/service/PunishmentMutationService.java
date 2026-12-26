package gg.modl.backend.player.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.player.data.punishment.IdentityRestriction;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.data.punishment.PunishmentNote;
import gg.modl.backend.player.data.punishment.PunishmentOperationResult;
import gg.modl.backend.player.data.punishment.PunishmentOperationStatus;
import gg.modl.backend.player.data.punishment.PunishmentOptionChange;
import gg.modl.backend.player.data.punishment.PunishmentPhase;
import gg.modl.backend.player.data.punishment.PunishmentState;
import gg.modl.backend.player.data.punishment.PunishmentToggleOption;
import gg.modl.backend.player.dto.request.AddModificationRequest;
import gg.modl.backend.player.dto.request.ModifyPunishmentTicketsRequest;
import gg.modl.backend.player.repository.PunishmentPatch;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.service.AppealWorkflowTransitionService;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import gg.modl.backend.ticket.service.TicketService;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PunishmentMutationService {
    public static final String APPEAL_REDUCTION_NOT_SHORTER = "APPEAL_REDUCTION_NOT_SHORTER";
    public static final String NOT_AWAITING_CONFIRMATION = "PUNISHMENT_NOT_AWAITING_CONFIRMATION";
    private static final long PERMANENT_DURATION = -1L;
    static final String STAT_WIPE_NOT_DUE = "No stat wipe is due for this punishment";
    private static final String RESTRICTION_HAS_NO_OPTIONS =
        "A ban until a username or skin change has no alt-blocking and no stat wipe";

    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final TicketService ticketService;
    private final AppealWorkflowTransitionService appealWorkflowTransitionService;
    private final IssuerNameResolver issuerNameResolver;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final LinkedBans linkedBans;
    private final PunishmentPromotion promotion;
    private final PunishmentRealtimePublisher realtimePublisher;
    private final PlayerStatusCalculator statusCalculator;
    private final TicketChangeAuthorizer ticketChangeAuthorizer;
    private final PunishmentAmendments amendments;
    private final MuteChannelPushes muteChannelPushes;

    public void addModification(Server server, UUID playerUuid, String punishmentId, AddModificationRequest request,
                                PunishmentShortening shortening) {
        PunishmentModificationType type = request.type();
        PunishmentDurationLimit.require(request.effectiveDuration());
        requireNotRollback(type);
        requireDurationWithDurationChange(request);
        requireReplyOnlyWithAppealDecision(request);
        unitOfWork.write(() -> {
            PunishmentRecord target = OwnedPunishments.require(punishmentRepository, playerUuid, punishmentId);
            Instant now = clock.instant();
            PunishmentModification entry = entryOf(request, now);
            PunishmentOptionChange optionChange = type.optionChange();
            if (optionChange != null) {
                applyOptionChange(server, target, optionChange, entry, shortening);
                return;
            }
            PunishmentPatch appealPart = appealDecisionOf(request)
                .map(decision -> PunishmentPatch.appealDecision(decision.outcome(), decision.appealTicketId()))
                .orElse(PunishmentPatch.NONE);
            if (type.isPardon()) {
                pardon(server, target, entry, appealPart);
            } else if (type.isDurationChange()) {
                requireAppealReductionShortens(type, target.punishment(), entry.effectiveDuration(), now);
                if (hasEnded(target.punishment(), now)) {
                    PunishmentOperationResult.ended().requireApplicable();
                }
                applyDurationChange(server, target, entry, appealPart, shortening, now);
            } else {
                amendments.append(target, entry, appealPart, List.of());
                publishModified(server, punishmentId);
            }
            syncLinkedAppealOutcome(server, punishmentId, request);
        });
    }

    private void pardon(Server server, PunishmentRecord target, PunishmentModification entry, PunishmentPatch appealPart) {
        if (!target.punishment().hasEndedEnforcement()) {
            PunishmentRecord pardoned = punishmentLifecycleService.applyPardon(server, target, entry, appealPart);
            unitOfWork.afterCommit(() -> realtimePublisher.punishmentPardoned(server, pardoned));
        } else if (!appealPart.equals(PunishmentPatch.NONE)) {
            punishmentRepository.patch(target.punishment().getId(), target.version(), appealPart);
            publishDetailsChanged(server, target.punishment().getId());
        }
    }

    private static boolean hasEnded(Punishment punishment, Instant now) {
        return PunishmentPhase.of(punishment, now) == PunishmentPhase.ENDED;
    }

    private int applyDurationChange(Server server, PunishmentRecord target, PunishmentModification entry, PunishmentPatch appealPart,
                                    PunishmentShortening shortening, Instant now) {
        String punishmentId = target.punishment().getId();
        long newDuration = Objects.requireNonNull(entry.effectiveDuration());
        shortening.requireFor(target.punishment(), newDuration, now);
        amendments.append(target, entry, appealPart.toBuilder().duration(newDuration).build(), List.of());
        promotion.promoteAfterCommit(server, target.playerId());
        publishModified(server, punishmentId);
        return linkedBans.changeDuration(server, punishmentId, newDuration, shortening);
    }

    public void confirmAutomated(Server server, UUID playerUuid, String punishmentId, PunishmentIssuer issuer,
                                 @Nullable String reason) {
        unitOfWork.write(() -> {
            PunishmentRecord target = OwnedPunishments.require(punishmentRepository, playerUuid, punishmentId);
            if (!target.punishment().awaitsConfirmation()) {
                throw new ConflictException("This punishment is not an automated punishment awaiting confirmation",
                    NOT_AWAITING_CONFIRMATION);
            }
            PunishmentModification modification = PunishmentEntries.modification(PunishmentModificationType.AUTOMATED_CONFIRMED,
                clock.instant(), PunishmentMapper.storedName(issuer.id(), issuer.name()), issuer.id(),
                Objects.requireNonNullElse(reason, ""), null);
            amendments.append(target, modification, PunishmentPatch.NONE, List.of());
            publishDetailsChanged(server, punishmentId);
        });
    }

    private static PunishmentModification entryOf(AddModificationRequest request, Instant now) {
        return new PunishmentModification(
            IdGenerator.generateShortId(),
            request.type().name(),
            now,
            PunishmentMapper.storedName(request.issuerId(), request.issuerName()),
            request.issuerId(),
            Objects.requireNonNullElse(request.reason(), ""),
            request.type().isDurationChange() ? request.effectiveDuration() : null,
            request.appealTicketId(),
            null);
    }

    private static void requireAppealReductionShortens(PunishmentModificationType type, Punishment punishment,
                                                       @Nullable Long effectiveDuration, Instant now) {
        if (type == PunishmentModificationType.APPEAL_DURATION_CHANGE
            && !PunishmentState.endsEarlierWith(punishment, effectiveDuration, now)) {
            throw new ValidationException("An appeal reduction must make the punishment end earlier",
                APPEAL_REDUCTION_NOT_SHORTER);
        }
    }

    private static void requireNotRollback(PunishmentModificationType type) {
        if (type == PunishmentModificationType.ROLLBACK) {
            throw new ValidationException("Punishments are rolled back from the audit page", "INVALID_ARGUMENT");
        }
    }

    private static void requireDurationWithDurationChange(AddModificationRequest request) {
        if (request.type().isDurationChange() && request.effectiveDuration() == null) {
            throw new ValidationException("A duration change needs the new duration", "INVALID_ARGUMENT");
        }
    }

    private static void requireReplyOnlyWithAppealDecision(AddModificationRequest request) {
        if (request.appealReply() != null && appealDecisionOf(request).isEmpty()) {
            throw new ValidationException("A reply can only be sent with an appeal decision", "INVALID_ARGUMENT");
        }
    }

    private void syncLinkedAppealOutcome(Server server, String punishmentId, AddModificationRequest request) {
        appealDecisionOf(request).ifPresent(decision -> {
            String issuerName = issuerNameResolver.resolve(request.issuerId(), request.issuerName(), server);
            appealWorkflowTransitionService.applyOutcomeForPunishment(
                server, decision.appealTicketId(), punishmentId, decision.outcome(), issuerName, request.appealReply());
        });
    }

    private static Optional<AppealDecision> appealDecisionOf(AddModificationRequest request) {
        String appealTicketId = request.appealTicketId();
        AppealWorkflowStatus outcome = request.type().appealOutcome();
        if (appealTicketId == null || outcome == null || !outcome.isDecision()) {
            return Optional.empty();
        }
        return Optional.of(new AppealDecision(outcome, appealTicketId));
    }

    private record AppealDecision(AppealWorkflowStatus outcome, String appealTicketId) {
    }

    public PunishmentOperationResult changeDuration(Server server, String punishmentId, @Nullable Long newDuration,
                                                    @Nullable String issuerName, @Nullable String issuerId,
                                                    PunishmentShortening shortening, @Nullable String reason) {
        PunishmentDurationLimit.require(newDuration);
        return unitOfWork.write(() -> {
            PunishmentRecord target = punishmentRepository.findById(punishmentId).orElse(null);
            if (target == null) {
                return PunishmentOperationResult.notFound("Punishment not found");
            }
            Instant now = clock.instant();
            if (hasEnded(target.punishment(), now)) {
                return PunishmentOperationResult.ended();
            }
            PunishmentModification entry = PunishmentEntries.modification(PunishmentModificationType.MANUAL_DURATION_CHANGE, now,
                PunishmentMapper.storedName(issuerId, issuerName), issuerId, Objects.requireNonNullElse(reason, ""),
                Objects.requireNonNullElse(newDuration, PERMANENT_DURATION));
            int cascaded = applyDurationChange(server, target, entry, PunishmentPatch.NONE, shortening, now);
            return PunishmentOperationResult.success(durationChangedMessage(cascaded), cascaded + 1);
        });
    }

    private static String durationChangedMessage(int cascaded) {
        if (cascaded == 0) {
            return "Duration changed";
        }
        return "Duration changed (cascaded to " + cascaded + " linked ban" + (cascaded > 1 ? "s" : "") + ")";
    }

    public PunishmentOperationResult toggleOption(Server server, String punishmentId, String option, boolean enabled,
                                                  @Nullable String issuerName, @Nullable String issuerId,
                                                  PunishmentShortening shortening) {
        PunishmentToggleOption toggleOption = PunishmentToggleOption.from(option);
        if (toggleOption == null) {
            return new PunishmentOperationResult(PunishmentOperationStatus.INVALID_REQUEST, "Invalid option", false, 0);
        }

        return unitOfWork.write(() -> {
            PunishmentRecord target = punishmentRepository.findById(punishmentId).orElse(null);
            if (target == null) {
                return PunishmentOperationResult.notFound("Punishment not found");
            }
            PunishmentOptionChange change = new PunishmentOptionChange(toggleOption, enabled);
            PunishmentModification entry = PunishmentEntries.modification(change.modificationType(),
                clock.instant(), PunishmentMapper.storedName(issuerId, issuerName), issuerId, "", null);
            applyOptionChange(server, target, change, entry, shortening);
            return PunishmentOperationResult.success("Option toggled", 1);
        });
    }

    private void applyOptionChange(Server server, PunishmentRecord target, PunishmentOptionChange change,
                                   PunishmentModification entry, PunishmentShortening shortening) {
        String punishmentId = target.punishment().getId();
        requireOptionOffered(server, target.punishment(), change);
        amendments.append(target, entry, optionPatch(change), List.of());
        if (change.endsAltBlocking()) {
            linkedBans.liftAutomatic(server, punishmentId, shortening);
        }
        if (change.changesMuteChannels()) {
            muteChannelPushes.publishAfterCommit(server, punishmentId);
            promotion.promoteAfterCommit(server, target.playerId());
        } else {
            publishModified(server, punishmentId);
        }
    }

    private void requireOptionOffered(Server server, Punishment punishment, PunishmentOptionChange change) {
        if (!change.enabled()) {
            return;
        }
        if (IdentityRestriction.isHeldBy(punishment)) {
            throw new ValidationException(RESTRICTION_HAS_NO_OPTIONS, "INVALID_ARGUMENT");
        }
        boolean offered = punishmentTypeService.getPunishmentTypeByOrdinal(server, punishment.getTypeOrdinal())
            .filter(change.option()::isOfferedBy)
            .isPresent();
        if (!offered) {
            throw new ValidationException(
                "This punishment type does not offer " + change.option().displayName(), "INVALID_ARGUMENT");
        }
    }

    private static PunishmentPatch optionPatch(PunishmentOptionChange change) {
        return switch (change.option()) {
            case ALT_BLOCKING -> PunishmentPatch.builder().altBlocking(change.enabled()).build();
            case STAT_WIPE -> PunishmentPatch.builder().wipeAfterExpiry(change.enabled()).build();
            case VOICE -> PunishmentPatch.builder().voiceMute(change.enabled()).build();
        };
    }

    public Optional<PunishmentOperationResult> statWipeRefusal(String punishmentId) {
        return unitOfWork.read(() -> punishmentRepository.findById(punishmentId)
            .map(target -> statWipeRefusal(target.punishment()))
            .orElseGet(() -> Optional.of(PunishmentOperationResult.notFound("Punishment not found"))));
    }

    public PunishmentOperationResult completeStatWipe(String punishmentId) {
        return unitOfWork.write(() -> {
            PunishmentRecord target = punishmentRepository.findById(punishmentId).orElse(null);
            if (target == null) {
                return PunishmentOperationResult.notFound("Punishment not found");
            }
            Optional<PunishmentOperationResult> refusal = statWipeRefusal(target.punishment());
            if (refusal.isPresent()) {
                return refusal.get();
            }
            punishmentRepository.patch(punishmentId, target.version(),
                PunishmentPatch.builder().statWipeCompletedAt(clock.instant()).build());
            return PunishmentOperationResult.success("Stat wipe acknowledged", 1);
        });
    }

    private Optional<PunishmentOperationResult> statWipeRefusal(Punishment punishment) {
        if (!punishment.data().wipeAfterExpiry()) {
            return Optional.of(PunishmentOperationResult.noOp("Stat wipe no longer enabled for this punishment"));
        }
        if (!statusCalculator.isStatWipeDue(punishment)) {
            return Optional.of(PunishmentOperationResult.noOp(STAT_WIPE_NOT_DUE));
        }
        return Optional.empty();
    }

    public PunishmentOperationResult modifyPunishmentTickets(Server server, String punishmentId, ModifyPunishmentTicketsRequest request) {
        return unitOfWork.write(() -> {
            PunishmentRecord target = punishmentRepository.findById(punishmentId).orElse(null);
            if (target == null) {
                return PunishmentOperationResult.notFound("Failed to modify punishment tickets");
            }
            applyTicketChanges(server, target, request);
            return PunishmentOperationResult.success("Punishment tickets modified", 1);
        });
    }

    public void modifyPunishmentTickets(Server server, UUID playerUuid, String punishmentId, ModifyPunishmentTicketsRequest request,
                                        @Nullable String staffEmail) {
        if (request.changesTicketStatus()) {
            ticketChangeAuthorizer.requirePermitted(server, staffEmail, EnumSet.of(TicketChange.STATUS));
        }
        unitOfWork.write(() -> {
            applyTicketChanges(server, OwnedPunishments.require(punishmentRepository, playerUuid, punishmentId), request);
        });
    }

    private void applyTicketChanges(Server server, PunishmentRecord target, ModifyPunishmentTicketsRequest request) {
        String punishmentId = target.punishment().getId();
        Set<String> original = new HashSet<>(target.punishment().getAttachedTicketIds());
        Set<String> updated = new LinkedHashSet<>(target.punishment().getAttachedTicketIds());
        if (request.addTicketIds() != null) {
            updated.addAll(request.addTicketIds());
        }
        if (request.removeTicketIds() != null) {
            request.removeTicketIds().forEach(updated::remove);
        }

        punishmentRepository.patch(punishmentId, target.version(), PunishmentPatch.NONE);
        punishmentRepository.replaceTickets(punishmentId, List.copyOf(updated));
        publishDetailsChanged(server, punishmentId);
        if (!request.modifyAssociatedTickets()) {
            return;
        }

        Set<String> changedInLockOrder = new TreeSet<>();
        updated.stream().filter(id -> !original.contains(id)).forEach(changedInLockOrder::add);
        original.stream().filter(id -> !updated.contains(id)).forEach(changedInLockOrder::add);
        if (changedInLockOrder.isEmpty()) {
            return;
        }
        String issuerName = issuerNameResolver.resolve(request.issuerId(), request.issuerName(), server);
        String punishedPlayerUuid = target.playerMinecraftUuid();
        for (String ticketId : changedInLockOrder) {
            if (updated.contains(ticketId)) {
                ticketService.closeTicketForPunishment(server, ticketId, punishedPlayerUuid, issuerName);
            } else {
                ticketService.reopenTicketForPunishment(server, ticketId, punishedPlayerUuid, issuerName);
            }
        }
    }

    public void linkAppealToPunishment(Server server, String playerUuid, String punishmentId,
                                       String appealId, PunishmentNote note) {
        unitOfWork.write(() -> {
            if (OwnedPunishments.find(punishmentRepository, playerUuid, punishmentId).isPresent()) {
                punishmentRepository.attachTicket(punishmentId, appealId, note);
            }
        });
    }

    private void publishModified(Server server, String punishmentId) {
        PunishmentRecord changed = OwnedPunishments.requireById(punishmentRepository, punishmentId);
        unitOfWork.afterCommit(() -> realtimePublisher.punishmentModified(server, changed));
    }

    private void publishDetailsChanged(Server server, String punishmentId) {
        PunishmentRecord changed = OwnedPunishments.requireById(punishmentRepository, punishmentId);
        unitOfWork.afterCommit(() -> realtimePublisher.punishmentDetailsChanged(server, changed));
    }
}
