package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

import java.util.ArrayList;
import java.util.List;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class PunishTypeLore {
    static final String SOCIAL_STATUS_LINE = "{social-status-line}";
    static final String GAMEPLAY_STATUS_LINE = "{gameplay-status-line}";
    static final String CLICK_HINT = "{click-hint}";

    private static final String PUNISH_KEY = "menus.punish.";
    private static final String STAFF_DESCRIPTION_LINE = "&7{staff-description}";
    private static final String SOCIAL_CATEGORY = "Social", GAMEPLAY_CATEGORY = "Gameplay";

    private PunishTypeLore() {
    }

    static List<String> defaultDescription(PunishmentTypeData type) {
        List<String> lines = new ArrayList<>();
        lines.add(STAFF_DESCRIPTION_LINE);
        lines.add("");
        if (SOCIAL_CATEGORY.equalsIgnoreCase(type.getCategory())) {
            lines.add(SOCIAL_STATUS_LINE);
            lines.add("");
        } else if (GAMEPLAY_CATEGORY.equalsIgnoreCase(type.getCategory())) {
            lines.add(GAMEPLAY_STATUS_LINE);
            lines.add("");
        }
        lines.add(CLICK_HINT);
        return lines;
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
