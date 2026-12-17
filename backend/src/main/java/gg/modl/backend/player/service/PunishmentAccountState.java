package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PunishmentAccountState {
    private final PlayerStatusCalculator statusCalculator;

    PunishmentView withAccountState(Punishment punishment, PunishmentTypeLookup types, PunishmentView view) {
        return view.withStanding(new PunishmentStanding(
            statusCalculator.isPunishmentActive(punishment),
            statusCalculator.getEffectiveExpiry(punishment),
            types.isAppealable(punishment.getTypeOrdinal())));
    }
}
