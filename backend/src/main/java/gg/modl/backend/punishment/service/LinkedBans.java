package gg.modl.backend.punishment.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.EnforcementCategoryResolver;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentDataView;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentPhase;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LinkedBans {
    private static final String PARENT_STOPPED_ALT_BLOCKING = "Auto-pardoned: alt-blocking was disabled on the parent ban";

    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PunishmentRepository punishmentRepository;
    private final PlayerPunishmentLock playerLock;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final AltBlockingParents altBlockingParents;
    private final PunishmentIssuing issuing;
    private final PunishmentAmendments amendments;
    private final PunishmentPromotion promotion;
    private final PunishmentRealtimePublisher realtimePublisher;

    public List<String> enforceAltBlockingBans(Server server, Player player) {
        if (hasActiveBan(player.getPunishments())) {
            return List.of();
        }
        String playerId = player.getId();
        if (altBlockingParents.amongLinked(playerId, clock.instant()).isEmpty()) {
            return List.of();
        }
        ResolvedCategory category = EnforcementCategoryResolver.resolve(
            punishmentTypeService.getPunishmentTypeByOrdinal(server, Punishment.LINKED_BAN_TYPE_ORDINAL).orElse(null),
            PunishmentDataView.ofMap(Map.of()));
        return unitOfWork.write(() -> issue(server, playerId, category).stream().toList());
    }

    PunishmentRecord lockParent(String reference) {
        return punishmentRepository.lockById(reference).orElseThrow(LinkedBans::unknownParent);
    }

    static ValidationException unknownParent() {
        return new ValidationException("linkedBanId must be the id of an existing punishment", "INVALID_ARGUMENT");
    }

    Optional<Length> remainingLength(PunishmentRecord parent, Instant now) {
        Punishment punishment = parent.punishment();
        if (punishment.enforcementCategory() != ResolvedCategory.BAN) {
            return Optional.empty();
        }
        return switch (PunishmentPhase.of(punishment, now)) {
            case ENDED -> Optional.empty();
            case UNSTARTED -> Optional.of(new Length(PunishmentState.currentLength(punishment)));
            case ACTIVE -> untilExpiry(PunishmentState.displayExpiry(punishment, now), now);
        };
    }

    private static Optional<Length> untilExpiry(@Nullable Instant expiry, Instant now) {
        if (expiry == null) {
            return Optional.of(new Length(null));
        }
        long remaining = expiry.toEpochMilli() - now.toEpochMilli();
        return remaining > 0 ? Optional.of(new Length(remaining)) : Optional.empty();
    }

    void pardon(Server server, String parentId, ParentEnding ending) {
        cascade(server, parentId, linkedBan -> true, null,
            (linkedBan, now) -> amendments.systemPardon(server, linkedBan, ending.reason(), now),
            realtimePublisher::punishmentsPardoned);
    }

    int changeDuration(Server server, String parentId, long newDuration, PunishmentShortening shortening) {
        return cascade(server, parentId, linkedBan -> true,
            (changed, now) -> shortening.requireForAll(changed, newDuration, now),
            (linkedBan, now) -> followDuration(server, linkedBan, newDuration, now),
            realtimePublisher::punishmentsModified);
    }

    void liftAutomatic(Server server, String parentId, PunishmentShortening shortening) {
        cascade(server, parentId, linkedBan -> linkedBan.data().linkedBanParentUuid() != null,
            (lifted, now) -> shortening.require(),
            (linkedBan, now) -> amendments.systemPardon(server, linkedBan, PARENT_STOPPED_ALT_BLOCKING, now),
            realtimePublisher::punishmentsPardoned);
    }

    private int cascade(Server server, String parentId, Predicate<Punishment> included, @Nullable CascadeRule rule,
                        BiConsumer<PunishmentRecord, Instant> change, BiConsumer<Server, List<PunishmentRecord>> announce) {
        return unitOfWork.write(() -> {
            Instant now = clock.instant();
            List<PunishmentRecord> affected = punishmentRepository.findLinkedBans(parentId).stream()
                .filter(linkedBan -> linkedBan.punishment().getTypeOrdinal() == Punishment.LINKED_BAN_TYPE_ORDINAL)
                .filter(linkedBan -> included.test(linkedBan.punishment()))
                .filter(linkedBan -> statusCalculator.isPunishmentActiveOrUnstarted(linkedBan.punishment()))
                .toList();
            if (affected.isEmpty()) {
                return 0;
            }
            if (rule != null) {
                rule.require(affected.stream().map(PunishmentRecord::punishment).toList(), now);
            }
            affected.forEach(linkedBan -> change.accept(linkedBan, now));

            Set<String> affectedIds = affected.stream()
                .map(linkedBan -> linkedBan.punishment().getId())
                .collect(Collectors.toSet());
            List<PunishmentRecord> changed = punishmentRepository.findLinkedBans(parentId).stream()
                .filter(linkedBan -> affectedIds.contains(linkedBan.punishment().getId()))
                .toList();
            unitOfWork.afterCommit(() -> announce.accept(server, changed));
            return affected.size();
        });
    }

    private void followDuration(Server server, PunishmentRecord linkedBan, long newDuration, Instant now) {
        PunishmentModification modification = PunishmentEntries.modification(PunishmentModificationType.MANUAL_DURATION_CHANGE,
            now, PunishmentEntries.SYSTEM_ISSUER, null, "Cascaded from parent ban duration change", newDuration);
        amendments.append(linkedBan, modification, PunishmentPatch.builder().duration(newDuration).build(),
            List.of(PunishmentEntries.systemNote("Duration changed (cascaded from parent ban)", now)));
        promotion.promoteAfterCommit(server, linkedBan.playerId());
    }

    private boolean hasActiveBan(List<Punishment> punishments) {
        return punishments.stream().anyMatch(punishment ->
            statusCalculator.getEffectiveCategory(punishment) == ResolvedCategory.BAN
                && statusCalculator.isPunishmentActive(punishment));
    }

    private Optional<String> issue(Server server, String playerId, ResolvedCategory category) {
        playerLock.lock(playerId);
        Instant now = clock.instant();
        if (hasActiveBan(punishmentRepository.findEnforcementRelevant(playerId, now))) {
            return Optional.empty();
        }
        PunishmentRecord parent = lockedParentToEnforce(playerId, now).orElse(null);
        Length length = parent == null ? null : remainingLength(parent, now).orElse(null);
        if (parent == null || length == null) {
            return Optional.empty();
        }

        Map<String, Object> data = new HashMap<>();
        PunishmentDataView view = PunishmentDataView.ofMap(data);
        view.setLinkedBanId(parent.punishment().getId());
        view.setLinkedBanParentUuid(parent.playerMinecraftUuid());
        view.setEnforcementCategory(category);
        if (length.millis() != null) {
            view.setDuration(length.millis());
        }
        PunishmentRecord issued = issuing.insert(server, playerId, new Punishment("", Punishment.LINKED_BAN_TYPE_ORDINAL,
            PunishmentEntries.SYSTEM_ISSUER, null, PunishmentIssuerKind.AUTOMATED, now, now, new ArrayList<>(),
            PunishmentEntries.linkedBanNotes(now), List.of(), List.of(), data), category);
        issuing.recordInLogs(server, issued, PunishmentEntries.SYSTEM_ISSUER, List.of());
        issuing.announce(server, issued, false);
        return Optional.of(issued.punishment().getId());
    }

    private Optional<PunishmentRecord> lockedParentToEnforce(String playerId, Instant now) {
        List<String> candidates = punishmentRepository
            .findActiveAltBlockingBansAmongLinked(playerId, altBlockingParents.sharedAccountLimit(), now).stream()
            .map(parent -> parent.punishment().getId())
            .toList();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        punishmentRepository.lockAll(candidates.stream().sorted().toList());
        List<PunishmentRecord> lockedParents = candidates.stream()
            .map(punishmentRepository::findById)
            .flatMap(Optional::stream)
            .toList();
        return altBlockingParents.enforceable(playerId, lockedParents).stream().findFirst();
    }

    record Length(@Nullable Long millis) {
    }

    private interface CascadeRule {
        void require(List<Punishment> affected, Instant now);
    }
}
