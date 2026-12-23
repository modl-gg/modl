package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MinecraftPunishmentViews {
    private final PlayerStatusCalculator statusCalculator;
    private final MinecraftEvidenceLinks evidenceLinks;
    private final MuteChannelRules muteChannelRules;

    public Function<Punishment, PunishmentView> forRequest(PunishmentTypeLookup types, Map<String, String> resolvedIssuers) {
        MuteChannelResolver channels = muteChannelRules.forRequest(types);
        return punishment -> of(punishment, channels, resolvedIssuers);
    }

    private PunishmentView of(Punishment punishment, MuteChannelResolver channels, Map<String, String> resolvedIssuers) {
        PunishmentStanding standing = new PunishmentStanding(
            statusCalculator.isPunishmentActive(punishment),
            statusCalculator.getEffectiveExpiry(punishment),
            channels.types().isAppealable(punishment.getTypeOrdinal()),
            channels.standing(punishment));
        return evidenceLinks.forDelivery(PunishmentMapper.toPunishmentView(punishment, channels.types(), resolvedIssuers, standing));
    }
}
