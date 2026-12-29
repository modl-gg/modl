package gg.modl.backend.punishment.type;

import java.util.List;

record MinecraftPunishmentTypesJson(int status, List<MinecraftPunishmentTypeJson> data) {
    MinecraftPunishmentTypesJson {
        data = List.copyOf(data);
    }
}
