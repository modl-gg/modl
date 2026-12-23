package gg.modl.backend.settings.controller;

import java.util.List;

record MinecraftPunishmentTypesJson(int status, List<MinecraftPunishmentTypeJson> data) {
    MinecraftPunishmentTypesJson {
        data = List.copyOf(data);
    }
}
