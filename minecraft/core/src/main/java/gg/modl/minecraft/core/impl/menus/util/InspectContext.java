package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import lombok.Value;
import lombok.experimental.Accessors;

@Value
@Accessors(fluent = true)
public class InspectContext {
    Account account;
    int punishmentCount;
    int noteCount;

    public static InspectContext of(PlayerProfileResponse response) {
        return new InspectContext(response.getProfile(), response.getPunishmentCount(), response.getNoteCount());
    }
}
