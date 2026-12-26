package gg.modl.backend.player.service;

import com.google.protobuf.TextFormat;
import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.dto.response.ActiveStaffMemberView;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.dto.response.Staff2faVerificationView;
import gg.modl.backend.player.dto.response.StaffNoticeView;
import gg.modl.backend.player.dto.response.SyncDataView;
import gg.modl.backend.player.dto.response.SyncInForceView;
import gg.modl.backend.player.dto.response.SyncPunishmentEntry;
import gg.modl.backend.player.dto.response.SyncResult;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.proto.modl.v1.SyncPunishmentOutcome;
import gg.modl.proto.modl.v1.SyncPunishmentWithModifications;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class SyncResultGoldenTest {
    @Test
    void aFullSyncAnswerHasTheReleasedJson() throws Exception {
        SimplePunishmentView punishment = new SimplePunishmentView(
            "punishment-1", "Ban", "BAN", 2, 2, true, 1_800_000_000_000L,
            "Rule violation", "Mod", 1_600_000_000_000L, "You are banned",
            List.of(new SimplePunishmentView.Modification("MANUAL_PARDON", 1_650_000_000_000L, 3_600_000L, "Admin")), false, MuteChannels.NONE, false);

        Map<String, Object> staffNotification = new LinkedHashMap<>();
        staffNotification.put("id", "ticket_1");
        staffNotification.put("type", "TICKET_CREATED");
        staffNotification.put("message", "created");
        staffNotification.put("timestamp", 1_600_000_000_000L);
        staffNotification.put("data", Map.of("ticketId", "1", "ticketUrl", "https://panel.example.com/ticket/1"));
        Map<String, Object> playerNotification = new LinkedHashMap<>();
        playerNotification.put("id", "n-1");
        playerNotification.put("type", "PLAYER_WARNING");
        playerNotification.put("message", "warned");
        playerNotification.put("timestamp", 1_600_000_000_000L);
        playerNotification.put("targetPlayerUuid", "uuid-1");
        playerNotification.put("data", Map.of("reason", "spam"));
        Map<String, Object> activeStaff = new LinkedHashMap<>();
        activeStaff.put("minecraftUuid", "staff-uuid");
        activeStaff.put("minecraftUsername", "ModMc");
        activeStaff.put("staffUsername", "Mod");
        activeStaff.put("staffId", "staff-1");
        activeStaff.put("staffRole", "Helper");
        activeStaff.put("superAdmin", false);
        activeStaff.put("permissions", List.of("ticket.view.all"));
        activeStaff.put("twoFactorSessionValid", true);

        SyncResult view = new SyncResult("2026-01-01T00:00:00Z", new SyncDataView(
            List.of(new SyncPunishmentEntry("uuid-1", "Byteful", punishment)),
            List.of(),
            List.of(new PlayerNotificationView("n-1", "PLAYER_WARNING", "warned", 1_600_000_000_000L, "uuid-1",
                Map.of("reason", "spam"))),
            List.of(new StaffNoticeView("ticket_1", StaffNoticeType.TICKET_CREATED, "created", 1_600_000_000_000L,
                Map.of("ticketId", "1", "ticketUrl", "https://panel.example.com/ticket/1"))),
            List.of(new ActiveStaffMemberView("staff-uuid", "ModMc", "Mod", "staff-1", "Helper", false,
                List.of("ticket.view.all"), true)),
            1_700_000_000_000L,
            1_700_000_001_000L,
            List.of(new Staff2faVerificationView("staff-uuid", "203.0.113.7")),
            "https://panel.example.com", List.of(new SyncInForceView("uuid-1", "Byteful", punishment, List.of()))));

        Map<String, Object> expectedData = new LinkedHashMap<>();
        expectedData.put("pendingPunishments", List.of(Map.of("minecraftUuid", "uuid-1", "username", "Byteful", "punishment", punishment)));
        expectedData.put("recentlyModifiedPunishments", List.of());
        expectedData.put("playerNotifications", List.of(playerNotification));
        expectedData.put("staffNotifications", List.of(staffNotification));
        expectedData.put("activeStaffMembers", List.of(activeStaff));
        expectedData.put("staffPermissionsUpdatedAt", 1_700_000_000_000L);
        expectedData.put("punishmentTypesUpdatedAt", 1_700_000_001_000L);
        expectedData.put("staff2faVerifications", List.of(Map.of("minecraftUuid", "staff-uuid", "ip", "203.0.113.7")));
        expectedData.put("panelUrl", "https://panel.example.com");
        expectedData.put("inForce", List.of(Map.of("minecraftUuid", "uuid-1", "username", "Byteful", "ban", punishment, "mutes", List.of())));
        Map<String, Object> expected = Map.of("timestamp", "2026-01-01T00:00:00Z", "data", expectedData);

        assertEquals(ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(expected)), ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(view)));
    }

    @Test
    void anAnswerWithoutTheOptionalSectionsLeavesTheirKeysOut() throws Exception {
        SyncResult view = new SyncResult("2026-01-01T00:00:00Z", new SyncDataView(
            List.of(), List.of(), List.of(), List.of(), List.of(),
            null, null, null, "https://panel.example.com", List.of()));

        Map<String, Object> expectedData = new LinkedHashMap<>();
        expectedData.put("pendingPunishments", List.of());
        expectedData.put("recentlyModifiedPunishments", List.of());
        expectedData.put("playerNotifications", List.of());
        expectedData.put("staffNotifications", List.of());
        expectedData.put("activeStaffMembers", List.of());
        expectedData.put("panelUrl", "https://panel.example.com");
        expectedData.put("inForce", List.of());
        Map<String, Object> expected = Map.of("timestamp", "2026-01-01T00:00:00Z", "data", expectedData);

        assertEquals(ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(expected)), ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(view)));
    }

    @Test
    void theInForceEntryCarriesEveryMuteOnceWithExplicitChannels() {
        SimplePunishmentView chat = mute("CHAT0001", new MuteChannels(true, false));
        SimplePunishmentView voice = mute("VOICE001", new MuteChannels(false, true));
        SyncDataView data = new SyncDataView(List.of(), List.of(), List.of(), List.of(), List.of(), null, null, null,
            "https://panel.example.com", List.of(
                new SyncInForceView("uuid-1", "Byteful", null, List.of(chat, voice)),
                new SyncInForceView("uuid-2", "Steve", null, List.of(voice))));

        String wire = TextFormat.printer().printToString(new SyncProtoFactory().toSyncData(data).toBuilder()
            .clearPanelUrl().build());

        assertEquals("""
            in_force {
              minecraft_uuid: "uuid-1"
              username: "Byteful"
              mutes {
            %s
              }
              mutes {
            %s
              }
            }
            in_force {
              minecraft_uuid: "uuid-2"
              username: "Steve"
              mutes {
            %s
              }
            }
            """.formatted(muteFields("CHAT0001", true, false), muteFields("VOICE001", false, true),
            muteFields("VOICE001", false, true)), wire);
    }

    @Test
    void aChangedPunishmentCarriesItsOutcome() {
        assertEquals("""
            minecraft_uuid: "uuid-1"
            username: "Byteful"
            punishment {
              id: "SHORTER1"
              modifications {
                type: "MANUAL_DURATION_CHANGE"
                timestamp: 1650000000000
                effective_duration: 3600000
              }
              outcome {
                expiration: 1800000000000
              }
            }
            """, TextFormat.printer().printToString(
                new SyncProtoFactory().toModifiedPunishment(changed("SHORTER1", 1_800_000_000_000L, false))));
        assertEquals(SyncPunishmentOutcome.getDefaultInstance(), outcomeOf(changed("PERMANENT", null, false)));
        assertEquals(SyncPunishmentOutcome.newBuilder().setEnded(true).build(), outcomeOf(changed("PARDONED", null, true)));
    }

    private static SyncPunishmentOutcome outcomeOf(SyncPunishmentEntry entry) {
        SyncPunishmentWithModifications punishment = new SyncProtoFactory().toModifiedPunishment(entry).getPunishment();
        assertTrue(punishment.hasOutcome());
        return punishment.getOutcome();
    }

    private static SyncPunishmentEntry changed(String id, @Nullable Long expiration, boolean ended) {
        return new SyncPunishmentEntry("uuid-1", "Byteful", new SimplePunishmentView(id, "Ban", "BAN", 2, 2, true, expiration,
            "Rule violation", "Mod", 1_600_000_000_000L, null,
            List.of(new SimplePunishmentView.Modification("MANUAL_DURATION_CHANGE", 1_650_000_000_000L, 3_600_000L, "Admin")),
            false, MuteChannels.NONE, ended));
    }

    private static SimplePunishmentView mute(String id, MuteChannels channels) {
        return new SimplePunishmentView(id, "Manual Mute", "MUTE", 1, 1, true, 1_800_000_000_000L, "Spam", "Mod",
            1_600_000_000_000L, null, List.of(), false, channels, false);
    }

    private static String muteFields(String id, boolean chat, boolean voice) {
        String fields = String.join("\n",
            "    type: \"Manual Mute\"",
            "    category: \"MUTE\"",
            "    expiration: 1800000000000",
            "    description: \"Spam\"",
            "    id: \"" + id + "\"",
            "    issuer_name: \"Mod\"",
            "    issued_at: 1600000000000",
            "    started: true",
            "    ordinal: 1",
            "    mutes_chat: " + chat);
        return voice ? fields + "\n    mutes_voice: true" : fields;
    }
}
