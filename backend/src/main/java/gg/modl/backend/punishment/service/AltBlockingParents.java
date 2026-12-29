package gg.modl.backend.punishment.service;

import gg.modl.address.AddressScope;
import gg.modl.backend.iplookup.settings.PlayerAddressSettingsStore;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AltBlockingParents {
    private final PunishmentRepository punishmentRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final PlayerAddressSettingsStore addressSettings;

    public List<PunishmentRecord> amongLinked(String playerId, Instant now) {
        return enforceable(playerId, punishmentRepository.findActiveAltBlockingBansAmongLinked(playerId, sharedAccountLimit(), now));
    }

    public List<PunishmentRecord> atAddress(@Nullable String playerId, @Nullable String address, Instant now) {
        if (address == null || !AddressScope.isPublicLiteral(address)) {
            return List.of();
        }
        return enforceable(playerId,
            punishmentRepository.findActiveAltBlockingBansAtAddress(address, playerId, sharedAccountLimit(), now));
    }

    List<PunishmentRecord> enforceable(@Nullable String playerId, List<PunishmentRecord> candidates) {
        List<PunishmentRecord> parents = candidates.stream().filter(this::enforcesAltBlocking).toList();
        if (parents.isEmpty() || playerId == null) {
            return parents;
        }
        LinkedBanExemptions exemptions = LinkedBanExemptions.of(punishmentRepository.findLinkedBansOfPlayer(playerId,
            parents.stream().map(parent -> parent.punishment().getId()).toList()), statusCalculator);
        return parents.stream().filter(parent -> !exemptions.covers(parent.punishment().getId())).toList();
    }

    int sharedAccountLimit() {
        return addressSettings.current().effectiveSharedAccountLimit();
    }

    private boolean enforcesAltBlocking(PunishmentRecord parent) {
        Punishment punishment = parent.punishment();
        return punishment.data().altBlocking()
            && punishment.enforcementCategory() == ResolvedCategory.BAN
            && statusCalculator.isPunishmentActive(punishment);
    }
}
