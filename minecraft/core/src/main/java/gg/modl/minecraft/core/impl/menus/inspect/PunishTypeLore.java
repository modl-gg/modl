package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

import java.util.List;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class PunishTypeLore {
    private static final String PUNISH_KEY = "menus.punish.";
    private static final String SOCIAL_CATEGORY = "Social", GAMEPLAY_CATEGORY = "Gameplay";

    private PunishTypeLore() {
    }

    static List<String> defaultDescription(PunishmentTypeData type, LocaleManager locale) {
        return locale.getMessageList(PUNISH_KEY + "default_description." + descriptionKind(type));
    }

    private static String descriptionKind(PunishmentTypeData type) {
        if (SOCIAL_CATEGORY.equalsIgnoreCase(type.getCategory())) return "social";
        if (GAMEPLAY_CATEGORY.equalsIgnoreCase(type.getCategory())) return "gameplay";
        return "other";
    }

    static ChatText clickHint(PunishmentTypeData type, LocaleManager locale) {
        return locale.text(PUNISH_KEY + clickHintKey(type));
    }

    static String clickHintKey(PunishmentTypeData type) {
        return issuesWithoutSeverity(type) ? "click_to_issue" : "click_to_select_severity";
    }

    static ChatText socialStatusLine(Object status, LocaleManager locale) {
        return locale.text(PUNISH_KEY + "social_offender_level", mapOf("status", status));
    }

    static ChatText gameplayStatusLine(Object status, LocaleManager locale) {
        return locale.text(PUNISH_KEY + "gameplay_offender_level", mapOf("status", status));
    }

    private static boolean issuesWithoutSeverity(PunishmentTypeData type) {
        return Boolean.TRUE.equals(type.getSingleSeverityPunishment())
                || Boolean.TRUE.equals(type.getPermanentUntilUsernameChange())
                || Boolean.TRUE.equals(type.getPermanentUntilSkinChange());
    }
}
