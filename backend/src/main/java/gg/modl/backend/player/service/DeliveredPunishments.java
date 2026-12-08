package gg.modl.backend.player.service;

import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.PunishmentTypeService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

    public List<SimplePunishmentView> of(Server server, List<Punishment> punishments) {
        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        List<Punishment> delivered = delivered(punishments, types);
        if (delivered.isEmpty()) {
            return List.of();
        }
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server, delivered);
        return deduplicated(delivered.stream()
            .map(punishment -> PunishmentMapper.toSimplePunishment(punishment, types, statusCalculator, resolvedIssuers))
            .toList());
    }

    public static Optional<SimplePunishmentView> refusal(List<SimplePunishmentView> delivered) {
        return delivered.stream().filter(punishment -> ResolvedCategory.BAN.name().equals(punishment.category())).findFirst();
    }

    public List<Map<String, Object>> pendingStatWipes(Player player, String username) {
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Punishment punishment : player.getPunishments()) {
            if (statusCalculator.isStatWipeDue(punishment)) {
                pending.add(Map.of(
                    "minecraftUuid", player.getMinecraftUuid().toString(),
                    "username", username,
                    "punishmentId", punishment.getId()));
            }
        }
        return pending;
    }

    private List<Punishment> delivered(List<Punishment> punishments, PunishmentTypeLookup types) {
        List<Punishment> delivered = new ArrayList<>();
        for (Punishment punishment : punishments) {
            if (!statusCalculator.isPunishmentActive(punishment)) {
                continue;
            }
            PunishmentType punishmentType = types.live(punishment.getTypeOrdinal());
            if (punishmentType != null && punishmentType.isKick()) {
                continue;
            }
            delivered.add(punishment);
        }
        for (Punishment punishment : punishments) {
            if (punishment.getTypeOrdinal() == Punishment.KICK_TYPE_ORDINAL && punishment.getStarted() == null
                && !punishment.hasEndedEnforcement()) {
                delivered.add(punishment);
            }
        }
        return delivered;
    }

    private static List<SimplePunishmentView> deduplicated(List<SimplePunishmentView> punishments) {
        Map<String, SimplePunishmentView> oldestByCategory = new LinkedHashMap<>();
        List<SimplePunishmentView> result = new ArrayList<>();
        for (SimplePunishmentView punishment : punishments) {
            String category = punishment.category();
            if (ResolvedCategory.BAN.name().equals(category) || ResolvedCategory.MUTE.name().equals(category)) {
                SimplePunishmentView existing = oldestByCategory.get(category);
                if (existing == null || punishment.issuedAt() < existing.issuedAt()) {
                    oldestByCategory.put(category, punishment);
                }
            } else {
                result.add(punishment);
            }
        }
        result.addAll(oldestByCategory.values());
        return result;
    }
}
