package gg.modl.backend.punishment.service;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.SafeUrls;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.EnforcementCategoryResolver;
import gg.modl.backend.punishment.data.IdentityRestriction;
import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.data.PunishmentDataView;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentOperationResult;
import gg.modl.backend.punishment.data.PunishmentOperationStatus;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.request.CreateEvidenceRequest;
import gg.modl.backend.punishment.dto.request.CreateNoteRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.MinecraftCreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.punishment.enforcement.OffenderLevel;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import gg.modl.backend.player.service.PlayerDataUtils;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.punishment.view.PunishmentMapper;

@Service
@RequiredArgsConstructor
public class PunishmentLifecycleService {
    public static final String TARGET_OFFLINE = "PUNISHMENT_TARGET_OFFLINE";
    public static final String ALREADY_IN_FORCE = "PUNISHMENT_ALREADY_IN_FORCE";
    private static final String IDENTITY_UNKNOWN = "IDENTITY_UNKNOWN";
    private static final String UNKNOWN_TYPE = "UNKNOWN_PUNISHMENT_TYPE";
    private static final String UNKNOWN_USERNAME_MESSAGE = "modl does not know this player's username, so a ban until they"
        + " change it could never lift. Use a manual ban, or try again after the player has joined.";
    private static final String UNKNOWN_SKIN_MESSAGE = "modl does not know this player's skin, so a ban until they change it"
        + " could never lift. Use a manual ban, or try again after the player has joined with a Minecraft account"
        + " (skins of offline-mode players cannot be checked).";
    private static final List<String> CLIENT_SETTABLE_SWITCHES = List.of(
        PunishmentData.ALT_BLOCKING,
        PunishmentData.WIPE_AFTER_EXPIRY,
        PunishmentData.SILENT,
        PunishmentData.VOICE_MUTE);

    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PlayerRepository playerRepository;
    private final PunishmentRepository punishmentRepository;
    private final PlayerPunishmentLock playerLock;
    private final EvidenceFileAttachments evidenceFiles;
    private final TicketService ticketService;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentDurationCalculator durationCalculator;
    private final IssuerNameResolver issuerNameResolver;
    private final PermissionService permissionService;
    private final RoleAuthorization roleAuthorization;
    private final MinecraftIssuerAuthorizer issuerAuthorizer;
    private final PunishmentChangePushes changePushes;
    private final PunishmentPromotion promotion;
    private final PunishmentAmendments amendments;
    private final PunishmentIssuing issuing;
    private final LinkedBans linkedBans;

    public String createPanelPunishment(Server server, UUID playerUuid, String actingEmail, PunishmentIssuer issuer,
                                        CreatePunishmentRequest request, @Nullable ReportReplyRequest reportReply) {
        requireMayIssue(server, actingEmail, request, reportReply);
        requireReportReplyAmongAttachedTickets(request, reportReply);
        PunishmentType type = punishmentTypeService.getPunishmentTypeByOrdinal(server, request.typeOrdinal()).orElse(null);
        return createPunishment(server, playerUuid, PanelPunishmentRequests.issuedBy(issuer, type, request), reportReply,
            Issuance.BY_STAFF);
    }

    public String createMinecraftPunishment(Server server, MinecraftCreatePunishmentRequest request) {
        MinecraftIssuer issuer = MinecraftIssuer.of(request.issuerId(), request.console());
        issuerAuthorizer.requirePermission(server, issuer, PermissionService.punishmentApplyPermissionId(request.typeOrdinal()));
        if (attachesTickets(request.attachedTicketIds())) {
            PunishmentTicketLinks.permissionsToAttachAtCreation()
                .forEach(permission -> issuerAuthorizer.requirePermission(server, issuer, permission));
        }
        UUID playerUuid = UuidUtils.requireCanonical(request.targetUuid());

        List<CreateNoteRequest> notes = request.notes() == null ? null : request.notes().stream()
            .map(CreateNoteRequest::new)
            .toList();

        return createPunishment(server, playerUuid, new CreatePunishmentRequest(
            request.issuerName(),
            issuer.staffId(),
            issuer.isConsole() ? PunishmentIssuerKind.CONSOLE : PunishmentIssuerKind.STAFF,
            request.typeOrdinal(),
            notes,
            null,
            request.attachedTicketIds(),
            request.severity(),
            request.status(),
            request.data(),
            request.reason(),
            request.duration()
        ), null, Issuance.FROM_GAME);
    }

    public String createSuggestedPunishment(Server server, UUID playerUuid, String actingEmail, CreatePunishmentRequest request) {
        requireMayApply(server, actingEmail, request.typeOrdinal());
        return createPunishment(server, playerUuid, request, null, Issuance.OF_APPLIED_SUGGESTION);
    }

    public String createAutomatedPunishment(Server server, UUID playerUuid, CreatePunishmentRequest request,
                                            PunishmentDurationCap cap) {
        return createPunishment(server, playerUuid, request, null, Issuance.automated(cap));
    }

    private void requireMayIssue(Server server, String email, CreatePunishmentRequest request,
                                 @Nullable ReportReplyRequest reportReply) {
        RoleAuthorization.PerformerAuthority performer = requireMayApply(server, email, request.typeOrdinal());
        if (performer.superAdmin()) {
            return;
        }
        if (attachesTickets(request.attachedTicketIds()) && !PunishmentTicketLinks.permissionsToAttachAtCreation().stream()
            .allMatch(permission -> permissionService.hasPermission(server, performer.roleId(), permission))) {
            throw new ForbiddenException("You do not have permission to link tickets to punishments");
        }
        if (reportReply != null
            && !permissionService.hasPermission(server, performer.roleId(), TicketChange.REPLY.permission())) {
            throw new ForbiddenException("You do not have permission to reply to tickets");
        }
    }

    private RoleAuthorization.PerformerAuthority requireMayApply(Server server, String email, int typeOrdinal) {
        RoleAuthorization.PerformerAuthority performer = roleAuthorization.panelPerformer(server, email);
        if (!performer.identified()) {
            throw new ForbiddenException("No authenticated user found for permission check");
        }
        if (performer.superAdmin()) {
            return performer;
        }
        if (punishmentTypeService.getPunishmentTypeByOrdinal(server, typeOrdinal).isEmpty()) {
            throw new ValidationException("Invalid punishment type");
        }
        String applyPermission = PermissionService.punishmentApplyPermissionId(typeOrdinal);
        if (!permissionService.hasPermission(server, performer.roleId(), applyPermission)) {
            throw new ForbiddenException("You do not have permission to apply this punishment type");
        }
        return performer;
    }

    private static boolean attachesTickets(@Nullable List<String> attachedTicketIds) {
        return attachedTicketIds != null && !attachedTicketIds.isEmpty();
    }

    private static void requireReportReplyAmongAttachedTickets(CreatePunishmentRequest request,
                                                               @Nullable ReportReplyRequest reportReply) {
        if (reportReply != null
            && (request.attachedTicketIds() == null || request.attachedTicketIds().stream().noneMatch(reportReply::repliesTo))) {
            throw new ValidationException("A report reply needs its report among the attached tickets", "INVALID_ARGUMENT");
        }
    }

    private String createPunishment(Server server, UUID playerUuid, CreatePunishmentRequest request,
                                    @Nullable ReportReplyRequest reportReply, Issuance issuance) {
        PunishmentType type = punishmentTypeService.getPunishmentTypeByOrdinal(server, request.typeOrdinal())
            .orElseThrow(() -> new ValidationException("This punishment type does not exist", UNKNOWN_TYPE));
        PunishmentTerms terms = PunishmentTerms.of(request, type);
        PunishmentCreationLimits.require(request, terms);
        String linkedBanParentId = linkedBanParentId(request);
        List<String> storageKeys = evidenceFiles.keysOf(requireSafeEvidenceUrls(request));

        return unitOfWork.write(() -> {
            Instant now = clock.instant();
            Player player = playerRepository.findByMinecraftUuid(playerUuid.toString())
                .orElseThrow(() -> new ResourceNotFoundException("Player not found"));
            requireOnlineTargetOfKick(type, player);
            playerLock.lock(player.getId());
            List<Punishment> existing = punishmentRepository.findByPlayer(player.getId());

            Map<String, Object> data = clientSettableData(request.data());
            data.putAll(issuance.decidedData());
            PunishmentDataView view = PunishmentDataView.ofMap(data);
            PunishmentRecord parent = linkedBanParentId == null ? null : linkedBans.lockParent(linkedBanParentId);
            if (parent != null) {
                view.setLinkedBanId(parent.punishment().getId());
            }
            applyTerms(terms, view);
            if (type.restrictsIdentity()) {
                view.removeOptions();
                blockIdentity(type, player, view);
            } else {
                applyLevelAndLength(server, request, terms, type, existing, parent, issuance.cap(), view, now);
            }
            ResolvedCategory category = EnforcementCategoryResolver.resolve(type, view);
            view.setEnforcementCategory(category);
            recordVoiceChoice(type, category, view);
            boolean awaitsAcknowledgement = view.removePendingAcknowledgement();
            boolean startsAtCreation = !category.isEnforced() && !type.isKick();
            List<String> ticketIds = request.attachedTicketIds() != null ? request.attachedTicketIds() : List.of();

            Punishment punishment = new Punishment(
                "",
                request.typeOrdinal(),
                PunishmentMapper.storedName(request.issuerId(), request.issuerName()),
                request.issuerId(),
                request.issuerKind(),
                now,
                startsAtCreation ? now : null,
                new ArrayList<>(),
                PunishmentEntries.creationNotes(request, now),
                PunishmentEntries.creationEvidence(request, now),
                ticketIds,
                data
            );
            boolean waitsToStart = promotion.mustWaitToStart(server, existing, punishment);
            if (waitsToStart && !issuance.mayQueue()) {
                throw new ConflictException("The player is already serving a punishment of this kind", ALREADY_IN_FORCE);
            }
            if (waitsToStart || (awaitsAcknowledgement && !startsAtCreation)) {
                view.setStatus(PunishmentStatus.UNSTARTED);
            }
            PunishmentRecord issued = issuing.insert(server, player.getId(), punishment, category);
            evidenceFiles.markAttached(storageKeys);
            String issuerName = issuerNameResolver.resolve(request.issuerId(), request.issuerName(), server);
            if (issuance.reports() == AttachedReports.ACCEPT) {
                closeReports(server, ticketIds, issued.playerMinecraftUuid(),
                    TicketAuthor.of(new PunishmentIssuer(issuerName, request.issuerId(), request.issuerKind())), reportReply);
            }
            issuing.recordInLogs(server, issued, issuerName, ticketIds);
            issuing.announce(server, issued, waitsToStart);
            return issued.punishment().getId();
        });
    }

    private static @Nullable String linkedBanParentId(CreatePunishmentRequest request) {
        Object reference = request.data() == null ? null : request.data().get(PunishmentData.LINKED_BAN_ID);
        if (reference != null && !(reference instanceof String)) {
            throw LinkedBans.unknownParent();
        }
        String parentId = (String) reference;
        if (parentId != null && !parentId.isBlank()) {
            return parentId;
        }
        if (request.typeOrdinal() == Punishment.LINKED_BAN_TYPE_ORDINAL) {
            throw new ValidationException("A linked ban needs the id of the ban it links to", "LINKED_BAN_PARENT_REQUIRED");
        }
        return null;
    }

    private static List<String> requireSafeEvidenceUrls(CreatePunishmentRequest request) {
        if (request.evidence() == null) {
            return List.of();
        }
        List<String> urls = new ArrayList<>();
        for (CreateEvidenceRequest evidence : request.evidence()) {
            SafeUrls.requireSafe(evidence.fileUrl(), "Invalid evidence URL");
            if (evidence.fileUrl() != null) {
                urls.add(evidence.fileUrl());
            }
        }
        return urls;
    }

    private static Map<String, Object> clientSettableData(@Nullable Map<String, Object> requestData) {
        Map<String, Object> data = new HashMap<>();
        if (requestData != null) {
            CLIENT_SETTABLE_SWITCHES.forEach(key -> {
                if (requestData.get(key) instanceof Boolean value) {
                    data.put(key, value);
                }
            });
        }
        return data;
    }

    private static void applyTerms(PunishmentTerms terms, PunishmentDataView view) {
        if (terms.severity() != null) {
            view.setSeverity(terms.severity());
        }
        if (terms.reason() != null) {
            view.setReason(terms.reason());
        }
    }

    private void applyLevelAndLength(Server server, CreatePunishmentRequest request, PunishmentTerms terms, PunishmentType type,
                                     List<Punishment> existing, @Nullable PunishmentRecord parent, PunishmentDurationCap cap,
                                     PunishmentDataView view, Instant now) {
        OffenderLevel selectedLevel = OffenseLevels.selectedIn(request);
        if (selectedLevel != null) {
            recordOffenseLevel(view, selectedLevel);
        }
        Long duration = terms.duration();
        if (duration == null && parent != null && request.typeOrdinal() == Punishment.LINKED_BAN_TYPE_ORDINAL) {
            duration = remainingLengthOf(parent, now);
        } else if (duration == null && (terms.severity() != null || OffenseLevels.escalates(type))) {
            OffenderLevel level = selectedLevel != null
                ? selectedLevel
                : durationCalculator.levelFromHistory(server, type, existing);
            duration = durationCalculator.derive(type, terms.severity(), level).duration();
            recordOffenseLevel(view, level);
        }
        duration = cap.apply(duration);
        if (duration != null && duration != 0) {
            view.setDuration(duration);
        }
    }

    private @Nullable Long remainingLengthOf(PunishmentRecord parent, Instant now) {
        return linkedBans.remainingLength(parent, now)
            .orElseThrow(() -> new ValidationException("linkedBanId must be the id of a ban that has not ended", "INVALID_ARGUMENT"))
            .millis();
    }

    private static void recordOffenseLevel(PunishmentDataView view, OffenderLevel level) {
        view.setOffenseLevel(level.storedName());
        view.setStatus(level.statusName());
    }

    private static void requireOnlineTargetOfKick(PunishmentType type, Player player) {
        if (type.isKick() && !player.data().isOnline()) {
            throw new ConflictException("This player is not online", TARGET_OFFLINE);
        }
    }

    private static void blockIdentity(PunishmentType type, Player player, PunishmentDataView data) {
        if (type.isPermanentUntilUsernameChange()) {
            String username = IdentityRestriction.knownOrNull(PlayerDataUtils.extractLatestUsername(player.getUsernames()));
            if (username != null) {
                data.setBlockedName(username);
            }
        }
        if (type.isPermanentUntilSkinChange()) {
            String skinHash = IdentityRestriction.knownOrNull(player.data().lastSkinHash());
            if (skinHash != null) {
                data.setBlockedSkin(skinHash);
            }
        }
        if (!IdentityRestriction.canLift(type, data)) {
            throw new ValidationException(
                type.isPermanentUntilSkinChange() ? UNKNOWN_SKIN_MESSAGE : UNKNOWN_USERNAME_MESSAGE, IDENTITY_UNKNOWN);
        }
    }

    private static void recordVoiceChoice(PunishmentType type, ResolvedCategory category, PunishmentDataView view) {
        if (category == ResolvedCategory.MUTE) {
            view.setIssuedVoiceScope(type.voiceScope());
            view.setVoiceMute(MuteChannels.covered(type.voiceScope(), view.voiceMuteOverride()).voice());
        }
    }

    private void closeReports(Server server, List<String> ticketIds, String punishedPlayerUuid, TicketAuthor author,
                              @Nullable ReportReplyRequest reportReply) {
        ticketIds.stream().distinct().sorted().forEach(ticketId -> {
            if (reportReply != null && reportReply.repliesTo(ticketId)) {
                ticketService.closeReportWithReply(server, ticketId, punishedPlayerUuid, reportReply.reply());
            } else {
                ticketService.closeTicketForPunishment(server, ticketId, punishedPlayerUuid, author);
            }
        });
    }

    public PunishmentOperationResult acknowledgePunishment(Server server, UUID playerUuid, String punishmentId, boolean executed) {
        return unitOfWork.write(() -> {
            Player player = playerRepository.findByMinecraftUuid(playerUuid.toString()).orElse(null);
            if (player == null) {
                return PunishmentOperationResult.notFound("Player not found: " + playerUuid);
            }
            playerLock.lock(player.getId());
            Punishment target = OwnedPunishments.find(punishmentRepository, playerUuid.toString(), punishmentId)
                .map(PunishmentRecord::punishment)
                .orElse(null);
            if (target == null) {
                return PunishmentOperationResult.notFound("Punishment not found: " + punishmentId + " for player: " + playerUuid);
            }
            if (!executed) {
                return acknowledgedWithoutChange("The server could not carry out the punishment; it is delivered again");
            }
            if (target.hasEndedEnforcement()) {
                return acknowledgedWithoutChange("Punishment has already ended");
            }
            if (target.hasUnstartedStatus()
                && promotion.waitsBehindAnother(server,
                    punishmentRepository.findEnforcementRelevant(player.getId(), clock.instant()), target)) {
                return acknowledgedWithoutChange("Punishment waits until the current one ends");
            }
            boolean started = target.getStarted() == null
                ? punishmentRepository.markStarted(punishmentId, clock.instant())
                : punishmentRepository.promote(punishmentId);
            if (!started) {
                return acknowledgedWithoutChange("Punishment already acknowledged");
            }
            changePushes.detailsChangedAfterCommit(server, punishmentId);
            return PunishmentOperationResult.success("Punishment acknowledged", 1);
        });
    }

    private static PunishmentOperationResult acknowledgedWithoutChange(String message) {
        return new PunishmentOperationResult(PunishmentOperationStatus.NO_OP, message, true, 0);
    }

    public PunishmentOperationResult pardonPunishment(Server server, String punishmentId, @Nullable String issuerName,
                                                      @Nullable String issuerId, @Nullable String reason,
                                                      @Nullable String expectedType) {
        ResolvedCategory expected = PardonTargets.categoryOf(expectedType);
        return unitOfWork.write(() -> {
            PunishmentRecord found = punishmentRepository.findById(punishmentId).orElse(null);
            if (found == null) {
                return PunishmentOperationResult.notFound("Punishment not found");
            }
            PardonTargets.requireCategory(found.punishment(), expected);
            if (found.punishment().hasEndedEnforcement()) {
                return PunishmentOperationResult.noOp(
                    "Punishment has already been " + (found.punishment().isPardoned() ? "pardoned" : "rolled back"));
            }

            PunishmentRecord pardoned = applyPardon(server, found, manualPardon(issuerName, issuerId, reason), PunishmentPatch.NONE);
            changePushes.pardonedAfterCommit(server, pardoned);
            return PunishmentOperationResult.success("Punishment pardoned", 1);
        });
    }

    public int pardonPunishments(Server server, Player player, List<Punishment> targets,
                                 @Nullable String issuerName, @Nullable String issuerId, @Nullable String reason) {
        List<String> targetIds = targets.stream().map(Punishment::getId).distinct().sorted().toList();
        if (targetIds.isEmpty()) {
            return 0;
        }
        String playerUuid = player.getMinecraftUuid().toString();
        return unitOfWork.write(() -> {
            List<PunishmentRecord> pardoned = new ArrayList<>();
            for (String id : targetIds) {
                PunishmentRecord found = OwnedPunishments.find(punishmentRepository, playerUuid, id).orElse(null);
                if (found == null || found.punishment().hasEndedEnforcement()) {
                    continue;
                }
                pardoned.add(applyPardon(server, found, manualPardon(issuerName, issuerId, reason), PunishmentPatch.NONE));
            }
            changePushes.pardonedAfterCommit(server, pardoned);
            return pardoned.size();
        });
    }

    private PunishmentModification manualPardon(@Nullable String issuerName, @Nullable String issuerId, @Nullable String reason) {
        return PunishmentEntries.modification(PunishmentModificationType.MANUAL_PARDON, clock.instant(),
            PunishmentMapper.storedName(issuerId, issuerName), issuerId, Objects.requireNonNullElse(reason, ""), null);
    }

    PunishmentRecord applyPardon(Server server, PunishmentRecord target, PunishmentModification entry, PunishmentPatch appealPart) {
        String punishmentId = target.punishment().getId();
        amendments.append(target, entry, appealPart.toBuilder().status(PunishmentStatus.PARDONED).build(), List.of());
        promotion.promoteAfterCommit(server, target.playerId());
        PunishmentRecord pardoned = OwnedPunishments.requireById(punishmentRepository, punishmentId);
        linkedBans.pardon(server, punishmentId, ParentEnding.PARDONED);
        return pardoned;
    }

    public PunishmentOperationResult rollbackPunishment(Server server, String punishmentId, PunishmentIssuer performer,
                                                        String reason) {
        return unitOfWork.write(() -> {
            PunishmentRecord found = punishmentRepository.findById(punishmentId).orElse(null);
            if (found == null) {
                return PunishmentOperationResult.notFound("Punishment not found");
            }
            if (found.punishment().hasRollback()) {
                return PunishmentOperationResult.noOp("Punishment has already been rolled back");
            }

            PunishmentModification modification = PunishmentEntries.modification(PunishmentModificationType.ROLLBACK,
                clock.instant(), PunishmentMapper.storedName(performer.id(), performer.name()), performer.id(), reason, null);
            amendments.append(found, modification, PunishmentPatch.NONE, List.of());
            promotion.promoteAfterCommit(server, found.playerId());
            changePushes.modifiedAfterCommit(server, punishmentId);
            linkedBans.pardon(server, punishmentId, ParentEnding.ROLLED_BACK);
            return PunishmentOperationResult.success("Punishment rolled back", 1);
        });
    }

    private enum AttachedReports {
        ACCEPT,
        LINK_ONLY
    }

    private record Issuance(AttachedReports reports, boolean mayQueue, Map<String, Object> decidedData, PunishmentDurationCap cap) {
        private static final Map<String, Object> AI_GENERATED = Map.of(PunishmentData.AI_GENERATED, true);

        static final Issuance BY_STAFF = new Issuance(AttachedReports.ACCEPT, true, Map.of(), PunishmentDurationCap.NONE);
        static final Issuance FROM_GAME = new Issuance(AttachedReports.ACCEPT, true,
            Map.of(PunishmentData.PENDING_ACKNOWLEDGEMENT, true), PunishmentDurationCap.NONE);
        static final Issuance OF_APPLIED_SUGGESTION =
            new Issuance(AttachedReports.LINK_ONLY, true, AI_GENERATED, PunishmentDurationCap.NONE);

        static Issuance automated(PunishmentDurationCap cap) {
            return new Issuance(AttachedReports.LINK_ONLY, false, AI_GENERATED, cap);
        }
    }
}
