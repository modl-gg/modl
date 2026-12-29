package gg.modl.backend.player.service;

import gg.modl.backend.iplookup.model.IpLookup;
import gg.modl.backend.iplookup.service.AddressForwardingMonitor;
import gg.modl.backend.iplookup.service.IpLookupService;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.repository.LoginRecord;
import gg.modl.backend.player.repository.LoginUpdate;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.LinkedBans;
import gg.modl.backend.punishment.service.RestrictionPardons;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LoginEnforcement {
    private final Clock clock;
    private final PlayerPresence playerPresence;
    private final PunishmentRepository punishmentRepository;
    private final RestrictionPardons restrictionPardons;
    private final PunishmentPromotion punishmentPromotion;
    private final LinkedBans linkedBans;
    private final AccountLinkingService accountLinkingService;
    private final IpLookupService ipLookupService;
    private final AddressForwardingMonitor forwardingMonitor;

    Enforced enforce(Server server, MinecraftLogin login, Presence presence, Instant now) {
        Optional<IpLookup> knownAddress = login.ip() == null ? Optional.empty() : ipLookupService.known(login.ip());
        LoginRecord record = playerPresence.recordLogin(server, new LoginUpdate(
            login.playerUuid().toString(), login.username(), login.ip(),
            knownAddress.map(lookup -> LookupGeo.of(lookup.facts())).orElse(null),
            login.serverName(), login.skinHash(), now, presence));
        if (presence == Presence.OPEN) {
            forwardingMonitor.observeLogin(login.ip(), login.serverName());
        }
        accountLinkingService.linkNewMatches(record.playerId(), now);
        if (login.ip() != null) {
            ipLookupService.refreshWhenStale(login.ip(), knownAddress);
        }

        Player loaded = standing(record.playerId(), login.playerUuid(), login.username());
        Player lifted = reloadedIfChanged(loaded, login,
            restrictionPardons.checkRestrictionAutoPardons(server, loaded, login.username(), login.skinHash()));
        Player promoted = reloadedIfChanged(lifted, login, punishmentPromotion.promote(server, lifted));
        Player player = reloadedIfChanged(promoted, login, linkedBans.enforceAltBlockingBans(server, promoted));
        return new Enforced(record, player);
    }

    Player standing(String playerId, UUID playerUuid, String username) {
        Instant now = clock.instant();
        return Player.builder()
            .id(playerId)
            .minecraftUuid(playerUuid)
            .usernames(new ArrayList<>(List.of(new UsernameEntry(username, now))))
            .punishments(new ArrayList<>(punishmentRepository.findEnforcementRelevant(playerId, now)))
            .build();
    }

    private Player reloadedIfChanged(Player player, MinecraftLogin login, List<String> changedPunishmentIds) {
        return changedPunishmentIds.isEmpty() ? player : standing(player.getId(), login.playerUuid(), login.username());
    }

    record Enforced(LoginRecord record, Player player) {
    }
}
