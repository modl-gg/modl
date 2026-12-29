package gg.modl.backend.punishment.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.IdentityRestriction;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestrictionPardons {
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PunishmentRepository punishmentRepository;
    private final PlayerPunishmentLock playerLock;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentAmendments amendments;
    private final LinkedBans linkedBans;
    private final PunishmentChangePushes changePushes;

    public List<String> checkRestrictionAutoPardons(Server server, Player player, String currentUsername,
                                             @Nullable String currentSkinHash) {
        if (liftedRestrictions(player.getPunishments(), currentUsername, currentSkinHash).isEmpty()) {
            return List.of();
        }
        String playerId = player.getId();
        return unitOfWork.write(() -> {
            playerLock.lock(playerId);
            List<LiftedRestriction> lifted = liftedRestrictions(
                punishmentRepository.findEnforcementRelevant(playerId, clock.instant()), currentUsername, currentSkinHash);
            lifted.forEach(restriction -> pardon(server, restriction));
            return lifted.stream().map(LiftedRestriction::punishmentId).toList();
        });
    }

    private List<LiftedRestriction> liftedRestrictions(List<Punishment> punishments, String username, @Nullable String skinHash) {
        List<LiftedRestriction> lifted = new ArrayList<>();
        for (Punishment punishment : punishments) {
            if (statusCalculator.isPunishmentActiveOrUnstarted(punishment)) {
                IdentityRestriction.liftReason(punishment, username, skinHash)
                    .ifPresent(reason -> lifted.add(new LiftedRestriction(punishment.getId(), reason)));
            }
        }
        return lifted;
    }

    private void pardon(Server server, LiftedRestriction restriction) {
        PunishmentRecord restricting = OwnedPunishments.requireById(punishmentRepository, restriction.punishmentId());
        PunishmentRecord pardoned = amendments.systemPardon(server, restricting, restriction.reason(), clock.instant());
        changePushes.pardonedAfterCommit(server, pardoned);
        linkedBans.pardon(server, restriction.punishmentId(), ParentEnding.LIFTED);
    }

    private record LiftedRestriction(String punishmentId, String reason) {
    }
}
