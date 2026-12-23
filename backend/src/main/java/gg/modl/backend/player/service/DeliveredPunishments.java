package gg.modl.backend.player.service;

import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.PendingStatWipeView;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DeliveredPunishments {
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final IssuerNameResolver issuerNameResolver;
    private final MuteChannelRules muteChannelRules;

    public List<SimplePunishmentView> of(Server server, List<Punishment> punishments) {
        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        List<EnforcedPunishmentChoice.Enforced> delivered = EnforcedPunishmentChoice.select(punishments, statusCalculator,
            punishment -> muteChannelRules.of(punishment, types));
        if (delivered.isEmpty()) {
            return List.of();
        }
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server,
            delivered.stream().map(EnforcedPunishmentChoice.Enforced::punishment).toList());
        return delivered.stream()
            .map(enforced -> PunishmentMapper.toSimplePunishment(enforced.punishment(), types, statusCalculator,
                resolvedIssuers, enforced.isMute() ? enforced.deliveredChannels() : null))
            .toList();
    }

    public static Optional<SimplePunishmentView> refusal(List<SimplePunishmentView> delivered) {
        return delivered.stream().filter(punishment -> ResolvedCategory.BAN.name().equals(punishment.category())).findFirst();
    }

    public List<PendingStatWipeView> pendingStatWipes(Player player, String username) {
        List<PendingStatWipeView> pending = new ArrayList<>();
        for (Punishment punishment : player.getPunishments()) {
            if (statusCalculator.isStatWipeDue(punishment)) {
                pending.add(new PendingStatWipeView(player.getMinecraftUuid().toString(), username, punishment.getId()));
            }
        }
        return pending;
    }
}
