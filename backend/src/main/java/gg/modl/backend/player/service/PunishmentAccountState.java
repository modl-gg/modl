package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.dto.response.PunishmentView;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PunishmentAccountState {
    public static final String ACTIVE_DATA_KEY = "active";
    public static final String EXPIRES_DATA_KEY = "expires";
    public static final String APPEALABLE_DATA_KEY = "isAppealable";

    private final PlayerStatusCalculator statusCalculator;

    PunishmentView withAccountState(Punishment punishment, PunishmentTypeLookup types, PunishmentView view) {
        Map<String, Object> data = new LinkedHashMap<>(view.data());
        data.put(ACTIVE_DATA_KEY, statusCalculator.isPunishmentActive(punishment));
        data.put(APPEALABLE_DATA_KEY, types.isAppealable(punishment.getTypeOrdinal()));
        data.remove(EXPIRES_DATA_KEY);
        Instant expires = statusCalculator.getEffectiveExpiry(punishment);
        if (expires != null) {
            data.put(EXPIRES_DATA_KEY, expires.toEpochMilli());
        }
        return new PunishmentView(view.id(), view.issuerName(), view.issued(), view.started(), view.typeOrdinal(),
            view.type(), view.modifications(), view.notes(), view.evidence(), view.attachedTicketIds(), data,
            view.playerUuid(), view.playerName());
    }
}
