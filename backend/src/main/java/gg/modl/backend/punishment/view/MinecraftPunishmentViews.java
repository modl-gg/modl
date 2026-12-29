package gg.modl.backend.punishment.view;

import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.dto.response.PunishmentStanding;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.enforcement.MuteChannelResolver;
import gg.modl.backend.punishment.enforcement.MuteChannelRules;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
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
