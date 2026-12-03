package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.locale.LocaleManager;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class PunishTypeLore {
    static final String SOCIAL_STATUS_LINE = "{social-status-line}";
    static final String GAMEPLAY_STATUS_LINE = "{gameplay-status-line}";
    static final String CLICK_HINT = "{click-hint}";

    private static final String PUNISH_KEY = "menus.punish.";

    private PunishTypeLore() {
    }

    static String clickHint(PunishmentTypeData type, LocaleManager locale) {
        return locale.getMessage(PUNISH_KEY + clickHintKey(type));
    }

    static String clickHintKey(PunishmentTypeData type) {
        return issuesWithoutSeverity(type) ? "click_to_issue" : "click_to_select_severity";
    }

    static String socialStatusLine(String status, LocaleManager locale) {
        return locale.getMessage(PUNISH_KEY + "social_offender_level", mapOf("status", status));
    }

    static String gameplayStatusLine(String status, LocaleManager locale) {
        return locale.getMessage(PUNISH_KEY + "gameplay_offender_level", mapOf("status", status));
    }

    private static boolean issuesWithoutSeverity(PunishmentTypeData type) {
        return Boolean.TRUE.equals(type.getSingleSeverityPunishment())
                || Boolean.TRUE.equals(type.getPermanentUntilUsernameChange())
                || Boolean.TRUE.equals(type.getPermanentUntilSkinChange());
    }
}
