package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.dto.response.PendingStatWipeView;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentMapper;
import gg.modl.backend.server.data.Server;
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
        MuteChannelResolver channels = muteChannelRules.forRequest(PunishmentTypeLookup.of(server, punishmentTypeService));
        List<EnforcedPunishmentChoice.Enforced> delivered =
            EnforcedPunishmentChoice.select(punishments, statusCalculator, channels, null);
        if (delivered.isEmpty()) {
            return List.of();
        }
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server,
            delivered.stream().map(EnforcedPunishmentChoice.Enforced::punishment).toList());
        return delivered.stream()
            .map(enforced -> PunishmentMapper.toSimplePunishment(enforced.punishment(), channels.types(), statusCalculator,
                resolvedIssuers, enforced.channels()))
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
