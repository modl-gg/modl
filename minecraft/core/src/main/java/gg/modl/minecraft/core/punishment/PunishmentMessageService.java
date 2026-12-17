package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public final class PunishmentMessageService {
    private final LocaleManager localeManager;
    private final PanelUrl panelUrl;

    public PunishmentMessageService(LocaleManager localeManager, PanelUrl panelUrl) {
        this.localeManager = localeManager;
        this.panelUrl = panelUrl;
    }

    public String getAppealUrl() {
        return panelUrl.appeal();
    }

    public String formatBanMessage(SimplePunishment ban) {
        return formatBanMessage(ban, PunishmentMessageContext.DEFAULT);
    }

    public String formatBanMessage(SimplePunishment ban, PunishmentMessageContext context) {
        return punishmentNotice(ban, context).legacyText();
    }

    public ChatText getMuteMessage(@Nullable SimplePunishment mute) {
        if (mute != null) return formatMuteMessage(mute, PunishmentMessageContext.CHAT);
        return localeManager.text("punishments.mute_fallback");
    }

    public ChatText formatMuteMessage(SimplePunishment mute, PunishmentMessageContext context) {
        return punishmentNotice(mute, context);
    }

    public String formatKickMessage(SimplePunishment kick, PunishmentMessageContext context) {
        return punishmentNotice(kick, context).legacyText();
    }

    private ChatText punishmentNotice(SimplePunishment punishment, PunishmentMessageContext context) {
        Map<String, String> variables = buildBasicPunishmentVariables(punishment);
        return localeManager.playerNotification(variables, punishment, context);
    }

    public ChatText formatPunishmentBroadcast(String username, SimplePunishment punishment) {
        Map<String, String> variables = new HashMap<>();
        variables.put("target", username);
        putPlayerFacingReason(variables, punishment);
        variables.put("duration", formatRemainingDuration(punishment));
        variables.put("appeal_url", getAppealUrl());
        variables.put("id", punishment.getId());
        variables.put("temp", punishment.isPermanent()
                ? localeManager.getMessage("punishment_words.permanently")
                : localeManager.getMessage("punishment_words.temporarily"));

        return localeManager.publicNotification(punishment, variables);
    }

    private void putPlayerFacingReason(Map<String, String> variables, SimplePunishment punishment) {
        String reason = localeManager.reasonOrDefault(punishment.getPlayerFacingReason());
        variables.put("reason", reason);
        variables.put("description", reason);
    }

    private String formatRemainingDuration(SimplePunishment punishment) {
        if (punishment.isPermanent() || punishment.getExpiration() == null) {
            return localeManager.getPermanentDurationWord();
        }
        return localeManager.formatSpan(punishment.getExpiration() - System.currentTimeMillis());
    }

    private Map<String, String> buildBasicPunishmentVariables(SimplePunishment punishment) {
        Map<String, String> variables = new HashMap<>();
        putPlayerFacingReason(variables, punishment);
        variables.put("duration", formatRemainingDuration(punishment));
        variables.put("id", punishment.getId());
        variables.put("appeal_url", getAppealUrl());
        variables.put("for_duration", localeManager.getForDurationSuffix(punishment));
        return variables;
    }
}
