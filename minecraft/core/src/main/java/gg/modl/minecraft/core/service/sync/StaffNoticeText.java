package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.StaffNoticeType;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class StaffNoticeText {
    static final String TICKET_ID = "ticketId", CREATOR = "creatorName", SERVER = "createdServer",
            REPORTED_PLAYER = "reportedPlayer", CATEGORY = "category", TICKET_TYPE = "ticketType",
            SUBJECT = "subject", FIRST_REPLY = "firstReplyContent";
    static final String GAMEPLAY_REPORT_TYPE = "player";
    private static final String CHAT_REPORT_TYPE = "chat";
    private static final String ISSUER = "issuer", ACTION = "action", PLAYER = "player", TYPE_NAME = "typeName";
    private static final String ALERT = "alert", LIVE_SERVER = "server", PLAYERS = "players";
    private static final String SELF_HARM_ALERT = "self-harm", THREAT_ALERT = "threats";
    private static final String KEY = "staff_notices.";

    private final LocaleManager locale;

    StaffNoticeText(LocaleManager locale) {
        this.locale = locale;
    }

    ChatText of(StaffNoticeType type, SyncResponse.StaffNotification notification) {
        Map<String, Object> data = notification.getData() != null ? notification.getData() : Collections.<String, Object>emptyMap();
        ChatText rendered = structured(type, data);
        return rendered != null ? rendered
                : locale.text(KEY + "fallback", mapOf("message", ChatText.value(notification.getMessage())));
    }

    private @Nullable ChatText structured(StaffNoticeType type, Map<String, Object> data) {
        switch (type) {
            case TICKET_CREATED:
                return ticketCreated(data);
            case PUNISHMENT_ISSUED:
                return punishmentIssued(data);
            case PUNISHMENT_PARDONED:
                return punishmentPardoned(data);
            case LIVE_PRIORITY_ALERT:
                return livePriorityAlert(data);
            case LIVE_RAID:
                return liveRaid(data);
        }
        return null;
    }

    private @Nullable ChatText ticketCreated(Map<String, Object> data) {
        String creator = text(data, CREATOR);
        String ticketId = text(data, TICKET_ID);
        if (creator == null || ticketId == null) return null;
        Map<String, Object> values = new HashMap<>();
        values.put("creator", creatorText(creator, text(data, SERVER)));
        String category = text(data, CATEGORY);
        if (category == null) {
            values.put("ticket", ChatText.value(ticketId));
            return locale.text(KEY + "ticket_created", values);
        }
        String reported = text(data, REPORTED_PLAYER);
        values.put("player", reported != null ? ChatText.value(reported) : locale.unknownWord());
        values.put("kind", locale.text(KEY + (CHAT_REPORT_TYPE.equals(category) ? "report_kind_chat" : "report_kind_gameplay")));
        return locale.text(KEY + "report_created", values);
    }

    private ChatText creatorText(String creator, @Nullable String server) {
        if (server == null) return ChatText.value(creator);
        return locale.text(KEY + "creator_on_server", mapOf("creator", ChatText.value(creator), "server", ChatText.value(server)));
    }

    private @Nullable ChatText punishmentIssued(Map<String, Object> data) {
        Map<String, Object> values = punishmentValues(data);
        String action = text(data, ACTION);
        if (values == null || action == null) return null;
        return locale.text(KEY + IssuedAction.fromWire(action).localeKey(), values);
    }

    private @Nullable ChatText punishmentPardoned(Map<String, Object> data) {
        Map<String, Object> values = punishmentValues(data);
        return values == null ? null : locale.text(KEY + "punishment_pardoned", values);
    }

    private @Nullable ChatText livePriorityAlert(Map<String, Object> data) {
        String alert = text(data, ALERT);
        String player = text(data, PLAYER);
        String server = text(data, LIVE_SERVER);
        if (alert == null || player == null || server == null) return null;
        String kind = SELF_HARM_ALERT.equals(alert) ? "live_alert_self_harm" : THREAT_ALERT.equals(alert) ? "live_alert_threat" : null;
        if (kind == null) return null;
        return locale.text(KEY + kind, mapOf("player", ChatText.value(player), "server", ChatText.value(server)));
    }

    private @Nullable ChatText liveRaid(Map<String, Object> data) {
        String server = text(data, LIVE_SERVER);
        String players = text(data, PLAYERS);
        if (server == null || players == null) return null;
        return locale.text(KEY + "live_raid", mapOf("server", ChatText.value(server), "players", ChatText.value(players)));
    }

    private static @Nullable Map<String, Object> punishmentValues(Map<String, Object> data) {
        String issuer = text(data, ISSUER);
        String player = text(data, PLAYER);
        String typeName = text(data, TYPE_NAME);
        if (issuer == null || player == null || typeName == null) return null;
        return mapOf("issuer", ChatText.value(issuer), "player", ChatText.value(player), "type", ChatText.value(typeName));
    }

    static String field(Map<String, Object> data, String key) {
        String value = text(data, key);
        return value != null ? value : "";
    }

    private static @Nullable String text(Map<String, Object> data, String key) {
        Object value = data.get(key);
        return value instanceof String && !((String) value).trim().isEmpty() ? (String) value : null;
    }
}
