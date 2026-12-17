package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class EnforcedPunishmentChoice {
    private static final Set<String> ONE_PER_PLAYER = Set.of(ResolvedCategory.BAN.name(), ResolvedCategory.MUTE.name());

    private EnforcedPunishmentChoice() {
    }

    static List<SimplePunishmentView> oldestBanAndMute(List<SimplePunishmentView> punishments) {
        Map<String, SimplePunishmentView> oldestByCategory = new LinkedHashMap<>();
        List<SimplePunishmentView> chosen = new ArrayList<>();
        for (SimplePunishmentView punishment : punishments) {
            String category = punishment.category();
            if (category == null || !ONE_PER_PLAYER.contains(category)) {
                chosen.add(punishment);
                continue;
            }
            SimplePunishmentView existing = oldestByCategory.get(category);
            if (existing == null || punishment.issuedAt() < existing.issuedAt()) {
                oldestByCategory.put(category, punishment);
            }
        }
        chosen.addAll(oldestByCategory.values());
        return chosen;
    }
}
