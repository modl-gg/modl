package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.dto.response.PunishmentView;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MinecraftPunishmentViews {
    private final PunishmentAccountState accountState;
    private final MinecraftEvidenceLinks evidenceLinks;

    public PunishmentView of(Punishment punishment, PunishmentTypeLookup types, Map<String, String> resolvedIssuers) {
        PunishmentView view = PunishmentMapper.toPunishmentView(punishment, types, resolvedIssuers);
        return evidenceLinks.forDelivery(accountState.withAccountState(punishment, types, view));
    }
}
