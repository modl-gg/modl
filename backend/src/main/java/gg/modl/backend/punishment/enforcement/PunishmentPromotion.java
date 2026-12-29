package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.OwnedPunishments;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PunishmentPromotion {
    private static final Comparator<Punishment> QUEUE_ORDER =
        Comparator.comparing(Punishment::getIssued).thenComparing(Punishment::getId);

    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PunishmentRepository punishmentRepository;
    private final PlayerPunishmentLock playerLock;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentRealtimePublisher realtimePublisher;
    private final PunishmentTypeService punishmentTypeService;
    private final MuteChannelRules muteChannelRules;
    private final ApplicationEventPublisher events;

    public List<String> promote(Server server, Player loaded) {
        if (promotable(loaded.getPunishments(), queueSlots(server)).isEmpty()) {
            return List.of();
        }
        return promote(server, loaded.getId());
    }

    public List<String> promote(Server server, String playerId) {
        return unitOfWork.write(() -> {
            playerLock.lock(playerId);
            List<PunishmentRecord> promoted = new ArrayList<>();
            List<Punishment> relevant = punishmentRepository.findEnforcementRelevant(playerId, clock.instant());
            for (Punishment candidate : promotable(relevant, queueSlots(server))) {
                if (punishmentRepository.promote(candidate.getId())) {
                    promoted.add(OwnedPunishments.requireById(punishmentRepository, candidate.getId()));
                }
            }
            unitOfWork.afterCommit(() -> realtimePublisher.punishmentsTookEffect(server, promoted));
            return promoted.stream().map(promotion -> promotion.punishment().getId()).toList();
        });
    }

    public void promoteAfterCommit(Server server, String playerId) {
        unitOfWork.afterCommit(() -> {
            try {
                promoteWhileOnline(server, playerId);
            } catch (RuntimeException e) {
                events.publishEvent(new PromotionMissed());
                throw e;
            }
        });
    }

    private void promoteWhileOnline(Server server, String playerId) {
        if (punishmentRepository.hasQueuedWhileOnline(playerId)) {
            promote(server, playerId);
        }
    }

    public boolean waitsBehindAnother(Server server, List<Punishment> punishments, Punishment target) {
        return waitsBehindAnother(punishments, target, queueSlots(server));
    }

    public boolean mustWaitToStart(Server server, List<Punishment> existing, Punishment created) {
        return allTaken(queueSlots(server), created,
            existing.stream().filter(statusCalculator::isPunishmentActiveOrUnstarted).toList());
    }

    private boolean waitsBehindAnother(List<Punishment> punishments, Punishment target, MuteChannelResolver slots) {
        Predicate<Punishment> holdsAheadOfTarget = other -> statusCalculator.isPunishmentActive(other)
            || (other.isUnstarted() && QUEUE_ORDER.compare(other, target) < 0);
        return allTaken(slots, target, punishments.stream()
            .filter(other -> !other.getId().equals(target.getId()))
            .filter(holdsAheadOfTarget)
            .toList());
    }

    private static boolean allTaken(MuteChannelResolver slots, Punishment candidate, List<Punishment> ahead) {
        Set<EnforcementSlot> wanted = slots.queueSlots(candidate);
        if (wanted.isEmpty()) {
            return false;
        }
        Set<EnforcementSlot> taken = EnumSet.noneOf(EnforcementSlot.class);
        ahead.forEach(other -> taken.addAll(slots.queueSlots(other)));
        return taken.containsAll(wanted);
    }

    private List<Punishment> promotable(List<Punishment> punishments, MuteChannelResolver slots) {
        return punishments.stream()
            .filter(Punishment::isUnstarted)
            .filter(candidate -> !slots.queueSlots(candidate).isEmpty())
            .filter(candidate -> !waitsBehindAnother(punishments, candidate, slots))
            .sorted(QUEUE_ORDER)
            .toList();
    }

    private MuteChannelResolver queueSlots(Server server) {
        return muteChannelRules.forRequest(PunishmentTypeLookup.of(server, punishmentTypeService));
    }
}
