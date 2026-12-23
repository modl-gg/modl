package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MinecraftPunishmentViews {
    private final PlayerStatusCalculator statusCalculator;
    private final MinecraftEvidenceLinks evidenceLinks;
    private final MuteChannelRules muteChannelRules;

    public PunishmentView of(Punishment punishment, PunishmentTypeLookup types, Map<String, String> resolvedIssuers) {
        PunishmentStanding standing = new PunishmentStanding(
            statusCalculator.isPunishmentActive(punishment),
            statusCalculator.getEffectiveExpiry(punishment),
            types.isAppealable(punishment.getTypeOrdinal()),
            muteChannelRules.of(punishment, types));
        return evidenceLinks.forDelivery(PunishmentMapper.toPunishmentView(punishment, types, resolvedIssuers, standing));
    }
}
