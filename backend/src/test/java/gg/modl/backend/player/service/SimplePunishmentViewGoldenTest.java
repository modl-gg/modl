package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentNote;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.SimplePunishment;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SimplePunishmentViewGoldenTest {
    private PlayerStatusCalculator statusCalculator;

    @BeforeEach
    void setUp() {
        statusCalculator = mock(PlayerStatusCalculator.class);
        when(statusCalculator.getEffectiveCategory(any(Punishment.class))).thenReturn(ResolvedCategory.NONE);
    }

    @Test
    void aFullViewHasTheReleasedJsonAndMapsToProto() {
        PunishmentType type = PunishmentType.builder()
            .ordinal(6)
            .name("Chat Abuse")
            .category("Social")
            .playerDescription("Watch your language")
            .build();
        List<PunishmentType> types = List.of(type);

        Map<String, Object> data = new HashMap<>();
        data.put("reason", "spam in chat");
        PunishmentModification pardon = new PunishmentModification(
            "mod-1", "MANUAL_PARDON", Instant.ofEpochMilli(1_650_000_000_000L), "Admin", null,
            "cleared", 3_600_000L, null, null);
        Punishment punishment = punishment(6, "Mod", null, List.of(pardon), List.of(autoNote()), data);

        when(statusCalculator.getEffectiveExpiry(punishment)).thenReturn(Instant.ofEpochMilli(1_800_000_000_000L));
        when(statusCalculator.getEffectiveCategory(punishment)).thenReturn(ResolvedCategory.MUTE);

        SimplePunishmentView view = viewOf(punishment, TestPunishmentTypes.lookupOf(types));

        assertJson(view, """
            {
              "id": "p-1",
              "type": "Chat Abuse",
              "category": "MUTE",
              "typeOrdinal": 6,
              "ordinal": 6,
              "started": true,
              "expiration": 1800000000000,
              "description": "Watch your language",
              "issuerName": "Mod",
              "issuedAt": 1600000000000,
              "playerDescription": "Watch your language",
              "modifications": [
                {
                  "type": "MANUAL_PARDON",
                  "timestamp": 1650000000000,
                  "effectiveDuration": 3600000,
                  "issuerName": "Admin"
                }
              ],
              "silent": false
            }
            """);

        SimplePunishment proto = SimplePunishmentProto.of(view);
        assertEquals("Chat Abuse", proto.getType());
        assertEquals("Watch your language", proto.getDescription());
        assertEquals("p-1", proto.getId());
        assertTrue(proto.getStarted());
        assertEquals(6, proto.getOrdinal());
        assertEquals("MUTE", proto.getCategory());
        assertEquals(1_800_000_000_000L, proto.getExpiration());
        assertEquals("Mod", proto.getIssuerName());
        assertEquals(punishment.getIssued().toEpochMilli(), proto.getIssuedAt());
        assertEquals("Watch your language", proto.getPlayerDescription());
        assertFalse(proto.getSilent());
    }

    @Test
    void aSilentPunishmentReachesThePluginAsSilent() {
        Map<String, Object> data = new HashMap<>();
        data.put("silent", true);
        Punishment punishment = punishment(6, "Mod", null, List.of(), List.of(), data);

        SimplePunishmentView view = viewOf(punishment, TestPunishmentTypes.lookupOf(List.of()));

        assertTrue(view.silent());
        assertTrue(SimplePunishmentProto.of(view).getSilent());
    }

    @Test
    void theOutcomeTellsWhetherThePunishmentEnded() {
        PunishmentModification pardon = new PunishmentModification(
            "mod-1", "MANUAL_PARDON", Instant.ofEpochMilli(1_650_000_000_000L), "Admin", null, null, null, null, null);
        PunishmentTypeLookup types = TestPunishmentTypes.lookupOf(List.of());

        assertTrue(viewOf(punishment(6, "Mod", null, List.of(pardon), List.of(), new HashMap<>()), types).ended());
        assertFalse(viewOf(punishment(6, "Mod", null, List.of(), List.of(), new HashMap<>()), types).ended());
    }

    @Test
    void absentOptionalsStayInTheJsonAsNull() {
        Map<String, Object> data = new HashMap<>();
        Punishment punishment = punishment(6, "Mod", null, List.of(), List.of(autoNote()), data);

        SimplePunishmentView view = viewOf(punishment, TestPunishmentTypes.lookupOf(List.of()));

        assertJson(view, """
            {
              "id": "p-1",
              "type": "Unknown",
              "category": "OTHER",
              "typeOrdinal": 6,
              "ordinal": 6,
              "started": true,
              "expiration": null,
              "description": null,
              "issuerName": "Mod",
              "issuedAt": 1600000000000,
              "playerDescription": null,
              "modifications": [],
              "silent": false
            }
            """);
        assertEquals("OTHER", view.category());
        assertNull(view.description());

        SimplePunishment proto = SimplePunishmentProto.of(view);
        assertEquals(0L, proto.getExpiration());
        assertEquals("", proto.getPlayerDescription());
        assertEquals("OTHER", proto.getCategory());
    }

    @Test
    void aModificationWithoutADateOrIssuerKeepsItsFields() {
        Map<String, Object> data = new HashMap<>();
        data.put("reason", "griefing");
        PunishmentModification modification = new PunishmentModification(
            "mod-2", "MANUAL_PARDON", null, null, null,
            "toggled", null, null, null);
        Punishment punishment = punishment(6, null, "staff-77", List.of(modification), List.of(), data);

        SimplePunishmentView view = viewOf(punishment, TestPunishmentTypes.lookupOf(List.of()));

        assertJson(view, """
            {
              "id": "p-1",
              "type": "Unknown",
              "category": "OTHER",
              "typeOrdinal": 6,
              "ordinal": 6,
              "started": true,
              "expiration": null,
              "description": null,
              "issuerName": "Unknown Staff",
              "issuedAt": 1600000000000,
              "playerDescription": null,
              "modifications": [
                {
                  "type": "MANUAL_PARDON",
                  "timestamp": null,
                  "effectiveDuration": 0,
                  "issuerName": "Console"
                }
              ],
              "silent": false
            }
            """);
        assertEquals(0L, view.modifications().get(0).effectiveDuration());
        assertEquals("Unknown Staff", view.issuerName());
        assertEquals("Console", view.modifications().get(0).issuerName());
    }

    @Test
    void aRemovedTypeKeepsItsStoredName() {
        PunishmentTypeService service = mock(PunishmentTypeService.class);
        Server server = TestServers.server("Demo", "owner@example.com");
        when(service.getPunishmentTypes(server)).thenReturn(List.of());
        when(service.getPunishmentTypeName(server, 6)).thenReturn("Griefing");
        Map<String, Object> data = new HashMap<>();
        data.put("reason", "broke spawn");
        Punishment punishment = punishment(6, "Mod", null, List.of(), List.of(autoNote()), data);

        SimplePunishmentView view = viewOf(punishment, PunishmentTypeLookup.of(server, service));

        assertJson(view, """
            {
              "id": "p-1",
              "type": "Griefing",
              "category": "OTHER",
              "typeOrdinal": 6,
              "ordinal": 6,
              "started": true,
              "expiration": null,
              "description": null,
              "issuerName": "Mod",
              "issuedAt": 1600000000000,
              "playerDescription": null,
              "modifications": [],
              "silent": false
            }
            """);
        assertNull(view.description());
        assertNull(view.playerDescription());
    }

    private SimplePunishmentView viewOf(Punishment punishment, PunishmentTypeLookup types) {
        return PunishmentMapper.toSimplePunishment(punishment, types, statusCalculator, Map.of(), MuteChannels.NONE);
    }

    private static void assertJson(SimplePunishmentView view, String expected) {
        assertEquals(ApplicationJson.MAPPER.readTree(expected).toString(), ApplicationJson.MAPPER.writeValueAsString(view));
    }

    private PunishmentNote autoNote() {
        return new PunishmentNote("note-auto", "issued 1d mute", Instant.now(), "Mod", null);
    }

    private Punishment punishment(
        int typeOrdinal,
        String issuerName,
        String issuerId,
        List<PunishmentModification> modifications,
        List<PunishmentNote> notes,
        Map<String, Object> data
    ) {
        return new Punishment(
            "p-1",
            typeOrdinal,
            issuerName,
            issuerId,
            PunishmentIssuerKind.STAFF,
            Instant.ofEpochMilli(1_600_000_000_000L),
            Instant.ofEpochMilli(1_600_000_100_000L),
            new ArrayList<>(modifications),
            new ArrayList<>(notes),
            new ArrayList<>(),
            new ArrayList<>(),
            data
        );
    }
}
