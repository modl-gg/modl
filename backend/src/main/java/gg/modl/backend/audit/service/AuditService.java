package gg.modl.backend.audit.service;

import gg.modl.backend.audit.data.AuditLevel;
import gg.modl.backend.audit.data.AuditLog;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.log.repository.AuditLogRepository;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentPhase;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.service.PunishmentShortening;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuditService {
    static final int BULK_PAGE_SIZE = 500;
    static final int BULK_WRITE_UNIT_SIZE = 50;
    static final int BULK_TYPES_MAX = 64;

    private static final String DEFAULT_ROLLBACK_REASON = "Admin rollback";
    private static final String UNKNOWN_PLAYER = "Unknown";
    private static final long PERMANENT_DURATION = -1L;
    private static final Comparator<PunishmentRecord> PARENTS_BEFORE_LINKED_BANS = Comparator
        .comparing((PunishmentRecord target) -> target.punishment().getTypeOrdinal() == Punishment.LINKED_BAN_TYPE_ORDINAL)
        .thenComparing(target -> target.punishment().getId());

    private final UnitOfWork unitOfWork;
    private final PunishmentRepository punishmentRepository;
    private final AuditLogRepository auditLogRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final PunishmentMutationService punishmentMutationService;
    private final IssuerNameResolver issuerNameResolver;
    private final Clock clock;

    public boolean rollbackPunishment(Server server, String punishmentId, @Nullable String reason, PunishmentIssuer performer) {
        requireShortReason(reason);
        String recordedReason = reason == null || reason.isBlank() ? DEFAULT_ROLLBACK_REASON : reason;
        return unitOfWork.write(() -> {
            PunishmentRecord target = punishmentRepository.findById(punishmentId).orElse(null);
            if (target == null) {
                return false;
            }
            if (!rollBack(server, target.punishment(), performer, recordedReason)) {
                throw new ValidationException("This punishment cannot be rolled back");
            }
            recordModeration(server, target, performer.name(), clock.instant(),
                "Rolled back " + typeNameOf(server, target) + " for " + playerNameOf(target),
                Map.of(
                    AuditMetadata.STAFF_USERNAME, issuerNameResolver.label(target.punishment(), server),
                    AuditMetadata.ROLLBACK_REASON, recordedReason));
            return true;
        });
    }

    private boolean rollBack(Server server, Punishment punishment, PunishmentIssuer performer, String reason) {
        return !punishment.hasRollback()
            && punishmentLifecycleService.rollbackPunishment(server, punishment.getId(), performer, reason).success();
    }

    public int bulkPardonByType(Server server, List<Integer> typeOrdinals, String reason, PunishmentIssuer performer) {
        requireShortReason(reason);
        Map<String, Object> details = Map.of(
            AuditMetadata.PARDON_REASON, Objects.requireNonNullElse(reason, ""),
            AuditMetadata.BULK_PARDON, true);
        return applyToTypesInBulkPhases(typeOrdinals, (target, now) -> {
            if (!punishmentLifecycleService.pardonPunishment(
                    server, target.punishment().getId(), performer.name(), performer.id(), reason, null).success()) {
                return false;
            }
            String description = "Bulk pardon: " + typeNameOf(server, target) + " for " + playerNameOf(target);
            recordModeration(server, target, performer.name(), now, description, details);
            return true;
        });
    }

    public int bulkSetExpirationByType(Server server, List<Integer> typeOrdinals, long newDurationMs, String reason,
                                       PunishmentIssuer performer, PunishmentShortening shortening) {
        requireShortReason(reason);
        long effectiveDuration = newDurationMs <= 0 ? PERMANENT_DURATION : newDurationMs;
        Map<String, Object> details = Map.of(
            AuditMetadata.REASON, Objects.requireNonNullElse(reason, ""),
            AuditMetadata.NEW_DURATION, newDurationMs,
            AuditMetadata.BULK_DURATION_CHANGE, true);
        return applyToTypesInBulkPhases(typeOrdinals, (target, now) -> {
            if (!punishmentMutationService.changeDuration(
                    server, target.punishment().getId(), effectiveDuration, performer.name(), performer.id(), shortening,
                    reason).success()) {
                return false;
            }
            String description = "Bulk duration change: " + typeNameOf(server, target) + " for " + playerNameOf(target);
            recordModeration(server, target, performer.name(), now, description, details);
            return true;
        });
    }

    private static void requireShortReason(@Nullable String reason) {
        if (reason != null && reason.codePointCount(0, reason.length()) > RequestValidationLimits.AUDIT_ROLLBACK_REASON_MAX_LENGTH) {
            throw new ValidationException("The reason must be at most " + RequestValidationLimits.AUDIT_ROLLBACK_REASON_MAX_LENGTH + " characters");
        }
    }

    private int applyToTypesInBulkPhases(List<Integer> typeOrdinals, BulkTargetAction action) {
        List<Integer> ordinals = typeOrdinals.stream().distinct().toList();
        if (ordinals.size() > BULK_TYPES_MAX) {
            throw new ValidationException("At most " + BULK_TYPES_MAX + " punishment types can be changed at once", "INVALID_ARGUMENT");
        }
        if (ordinals.isEmpty()) {
            return 0;
        }
        Instant now = clock.instant();
        return applyByIds(
            afterId -> punishmentRepository.pageIdsByTypes(ordinals, PunishmentPhase.NOT_ENDED, now, afterId, BULK_PAGE_SIZE),
            target -> PunishmentPhase.NOT_ENDED.contains(PunishmentPhase.of(target.punishment(), now)) && action.apply(target, now));
    }

    private int applyByIds(TargetIds pages, Predicate<PunishmentRecord> action) {
        int affected = 0;
        String afterId = null;
        do {
            String from = afterId;
            List<String> ids = unitOfWork.read(() -> pages.after(from));
            for (int start = 0; start < ids.size(); start += BULK_WRITE_UNIT_SIZE) {
                List<String> unit = ids.subList(start, Math.min(start + BULK_WRITE_UNIT_SIZE, ids.size()));
                affected += unitOfWork.write(() -> applyPage(unit, action));
            }
            afterId = ids.size() < BULK_PAGE_SIZE ? null : ids.getLast();
        } while (afterId != null);
        return affected;
    }

    private int applyPage(List<String> ids, Predicate<PunishmentRecord> action) {
        List<PunishmentRecord> targets = punishmentRepository.findByIds(ids).stream()
            .sorted(PARENTS_BEFORE_LINKED_BANS)
            .toList();
        int affected = 0;
        for (PunishmentRecord target : targets) {
            if (action.test(target)) {
                affected++;
            }
        }
        return affected;
    }

    private void recordModeration(
        Server server, PunishmentRecord target, String performer, Instant at, String description, Map<String, Object> details) {
        Map<String, Object> metadata = new HashMap<>(details);
        metadata.put(AuditMetadata.PUNISHMENT_ID, target.punishment().getId());
        metadata.put(AuditMetadata.PLAYER_ID, target.playerMinecraftUuid());
        metadata.put(AuditMetadata.PLAYER_NAME, playerNameOf(target));
        metadata.put(AuditMetadata.PUNISHMENT_TYPE, typeNameOf(server, target));
        auditLogRepository.insert(AuditLog.builder()
            .created(at)
            .level(AuditLevel.MODERATION.storedName())
            .source(AuditActor.displayNameFor(performer))
            .description(description)
            .metadata(metadata)
            .build());
    }

    private String typeNameOf(Server server, PunishmentRecord target) {
        return punishmentTypeService.getPunishmentTypeName(server, target.punishment().getTypeOrdinal());
    }

    private static String playerNameOf(PunishmentRecord target) {
        return Objects.requireNonNullElse(target.playerUsername(), UNKNOWN_PLAYER);
    }

    @FunctionalInterface
    private interface TargetIds {
        List<String> after(@Nullable String afterId);
    }

    @FunctionalInterface
    private interface BulkTargetAction {
        boolean apply(PunishmentRecord target, Instant now);
    }
}
