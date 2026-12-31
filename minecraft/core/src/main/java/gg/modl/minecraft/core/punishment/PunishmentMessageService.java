package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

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

    public ChatText formatBanMessage(SimplePunishment ban, PunishmentMessageContext context) {
        return punishmentNotice(ban, context);
    }

    public ChatText withAppealCodes(ChatText refusal, List<WaitingAppealCode> codes) {
        if (codes.isEmpty()) return refusal;
        List<ChatText> lines = new ArrayList<>();
        lines.add(refusal);
        lines.add(ChatText.empty());
        for (WaitingAppealCode code : codes) lines.add(appealCode(code));
        return ChatText.joinLines(lines);
    }

    public ChatText appealCode(WaitingAppealCode code) {
        return localeManager.text("punishments.appeal_code", mapOf("id", code.getPunishmentId(), "code", code.getCode()));
    }

    public ChatText getMuteMessage(@Nullable SimplePunishment mute) {
        if (mute != null) return formatMuteMessage(mute, PunishmentMessageContext.CHAT);
        return localeManager.text("punishments.mute_fallback");
    }

    public ChatText formatMuteMessage(SimplePunishment mute, PunishmentMessageContext context) {
        return punishmentNotice(mute, context);
    }

    public ChatText formatKickMessage(SimplePunishment kick, PunishmentMessageContext context) {
        return punishmentNotice(kick, context);
    }

    private ChatText punishmentNotice(SimplePunishment punishment, PunishmentMessageContext context) {
        Map<String, Object> variables = buildBasicPunishmentVariables(punishment);
        return localeManager.playerNotification(variables, punishment, context);
    }

    public ChatText formatPunishmentBroadcast(String username, SimplePunishment punishment) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("target", username);
        putPlayerFacingReason(variables, punishment);
        variables.put("duration", formatRemainingDuration(punishment));
        variables.put("appeal_url", getAppealUrl());
        variables.put("id", punishment.getId());
        variables.put("temp", punishment.isPermanent()
                ? localeManager.text("punishment_words.permanently")
                : localeManager.text("punishment_words.temporarily"));

        return localeManager.publicNotification(punishment, variables);
    }

    private void putPlayerFacingReason(Map<String, Object> variables, SimplePunishment punishment) {
        ChatText reason = localeManager.renderedReason(punishment.getPlayerFacingReason());
        variables.put("reason", reason);
        variables.put("description", reason);
    }

    private ChatText formatRemainingDuration(SimplePunishment punishment) {
        if (punishment.isPermanent() || punishment.getExpiration() == null) {
            return localeManager.permanentDurationWord();
        }
        return localeManager.formatSpan(punishment.getExpiration() - System.currentTimeMillis());
    }

    private Map<String, Object> buildBasicPunishmentVariables(SimplePunishment punishment) {
        Map<String, Object> variables = new HashMap<>();
        putPlayerFacingReason(variables, punishment);
        variables.put("duration", formatRemainingDuration(punishment));
        variables.put("id", punishment.getId());
        variables.put("appeal_url", getAppealUrl());
        variables.put("for_duration", localeManager.getForDurationSuffix(punishment));
        return variables;
    }
}
