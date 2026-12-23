package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.StaffNoticeType;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.proto.fixtures.NoticeFields;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StaffNoticeFieldsTest {
    private final LocaleManager locale = new LocaleManager();
    private final StaffNoticeText text = new StaffNoticeText(locale);

    @Test
    void theFixtureDescribesEveryStaffNoticeTypeThePluginRenders() {
        List<String> types = new ArrayList<>();
        for (StaffNoticeType type : StaffNoticeType.values()) types.add(type.name());

        assertEquals(types, new ArrayList<>(NoticeFields.staffNotices().keySet()));
    }

    @Test
    void thePluginReadsExactlyTheIssuedActionsTheBackendSends() {
        List<String> actions = new ArrayList<>();
        for (IssuedAction action : IssuedAction.values()) actions.add(action.wireName());

        assertEquals(NoticeFields.issuedActions(), actions);
    }

    @Test
    void aReportIsRenderedFromTheFieldsTheBackendSends() {
        Map<String, Object> data = fields(StaffNoticeType.TICKET_CREATED);
        data.put("category", "chat");

        Map<String, Object> creator = new HashMap<>();
        creator.put("creator", ChatText.value(sample("creatorName")));
        creator.put("server", ChatText.value(sample("createdServer")));
        Map<String, Object> values = new HashMap<>();
        values.put("creator", locale.text("staff_notices.creator_on_server", creator));
        values.put("player", ChatText.value(sample("reportedPlayer")));
        values.put("kind", locale.text("staff_notices.report_kind_chat"));
        assertEquals(locale.text("staff_notices.report_created", values), render(StaffNoticeType.TICKET_CREATED, data));
    }

    @Test
    void everyIssuedActionIsRenderedFromTheFieldsTheBackendSends() {
        for (String action : NoticeFields.issuedActions()) {
            Map<String, Object> data = fields(StaffNoticeType.PUNISHMENT_ISSUED);
            data.put("action", action);

            assertEquals(locale.text("staff_notices.punishment_issued." + action, punishmentValues()),
                    render(StaffNoticeType.PUNISHMENT_ISSUED, data), action);
        }
    }

    @Test
    void aPardonIsRenderedFromTheFieldsTheBackendSends() {
        assertEquals(locale.text("staff_notices.punishment_pardoned", punishmentValues()),
                render(StaffNoticeType.PUNISHMENT_PARDONED, fields(StaffNoticeType.PUNISHMENT_PARDONED)));
    }

    @Test
    void liveAlertsAreRenderedFromTheFieldsTheBackendSends() {
        Map<String, Object> data = fields(StaffNoticeType.LIVE_PRIORITY_ALERT);
        data.put("alert", "self-harm");
        Map<String, Object> values = new HashMap<>();
        values.put("player", ChatText.value(sample("player")));
        values.put("server", ChatText.value(sample("server")));
        assertEquals(locale.text("staff_notices.live_alert_self_harm", values), render(StaffNoticeType.LIVE_PRIORITY_ALERT, data));

        data.put("alert", "threats");
        assertEquals(locale.text("staff_notices.live_alert_threat", values), render(StaffNoticeType.LIVE_PRIORITY_ALERT, data));

        data.put("alert", "unknown");
        assertEquals(locale.text("staff_notices.fallback", Collections.<String, Object>singletonMap("message",
                ChatText.value("fallback"))), render(StaffNoticeType.LIVE_PRIORITY_ALERT, data));
    }

    @Test
    void aRaidIsRenderedFromTheFieldsTheBackendSends() {
        Map<String, Object> values = new HashMap<>();
        values.put("server", ChatText.value(sample("server")));
        values.put("players", ChatText.value(sample("players")));
        assertEquals(locale.text("staff_notices.live_raid", values), render(StaffNoticeType.LIVE_RAID, fields(StaffNoticeType.LIVE_RAID)));
    }

    private ChatText render(StaffNoticeType type, Map<String, Object> data) {
        return text.of(type, new SyncResponse.StaffNotification("notice-1", type.name(), "fallback", data, 1L));
    }

    private static Map<String, Object> punishmentValues() {
        Map<String, Object> values = new HashMap<>();
        values.put("issuer", ChatText.value(sample("issuer")));
        values.put("player", ChatText.value(sample("player")));
        values.put("type", ChatText.value(sample("typeName")));
        return values;
    }

    private static Map<String, Object> fields(StaffNoticeType type) {
        Map<String, Object> data = new HashMap<>();
        for (String field : NoticeFields.staffNotice(type.name())) data.put(field, sample(field));
        return data;
    }

    private static String sample(String field) {
        return field + "-value";
    }
}
