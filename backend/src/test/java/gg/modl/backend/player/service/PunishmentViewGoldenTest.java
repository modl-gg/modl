package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.player.data.punishment.MuteStanding;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentEvidence;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentNote;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.support.ApplicationJson;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PunishmentViewGoldenTest {
    private static final Map<String, String> ISSUERS = Map.of("staff-1", "Resolved Mod");
    private static final PunishmentStanding STANDING =
        new PunishmentStanding(true, Instant.ofEpochMilli(1_600_086_410_000L), true, MuteStanding.NONE);
    private static final List<PunishmentType> TYPES = List.of(PunishmentType.builder().ordinal(3).name("Cheating").build());

    private static final String FULL_JSON = "{\"id\":\"p-1\",\"issuerName\":\"Resolved Mod\","
        + "\"issued\":\"2020-09-13T12:26:40.000Z\",\"started\":\"2020-09-13T12:26:50.000Z\","
        + "\"typeOrdinal\":3,\"type\":\"Cheating\","
        + "\"modifications\":[{\"id\":\"mod-1\",\"type\":\"DURATION_CHANGE\",\"date\":\"2020-09-13T12:27:30.000Z\","
        + "\"issuerName\":\"Resolved Mod\",\"reason\":\"extended\",\"effectiveDuration\":7200000,"
        + "\"data\":{\"duration\":\"temporary\"},\"issuerId\":\"staff-1\",\"appealTicketId\":\"ticket-9\"},"
        + "{\"id\":\"mod-2\",\"type\":\"MANUAL_PARDON\",\"date\":\"2020-09-13T12:27:35.000Z\","
        + "\"issuerName\":\"Console\",\"reason\":\"\"}],"
        + "\"notes\":[{\"id\":\"note-1\",\"text\":\"manual note\",\"issuerName\":\"Console\","
        + "\"date\":\"2020-09-13T12:27:40.000Z\"}],"
        + "\"evidence\":[{\"text\":\"screenshot\",\"url\":\"https://example.com/e.png\",\"type\":\"FILE\","
        + "\"uploadedBy\":\"Resolved Mod\",\"uploadedAt\":\"2020-09-13T12:27:50.000Z\",\"fileName\":\"e.png\","
        + "\"fileType\":\"image/png\",\"fileSize\":2048,\"uploadedById\":\"staff-1\"},"
        + "{\"url\":\"https://example.com/v\",\"type\":\"url\",\"uploadedBy\":\"Console\","
        + "\"uploadedAt\":\"2020-09-13T12:27:55.000Z\"}],"
        + "\"attachedTicketIds\":[\"ticket-1\",\"ticket-2\"],"
        + "\"data\":{\"reason\":\"x-ray\",\"severity\":\"regular\",\"typeName\":\"Cheating\","
        + "\"active\":true,\"isAppealable\":true,\"expires\":1600086410000}";

    @Test
    void aFullyPopulatedViewKeepsItsV1JsonShape() throws Exception {
        PunishmentView view = TestPunishmentViews.of(fullyPopulatedPunishment(), TYPES, ISSUERS, STANDING);

        assertEquals(FULL_JSON + "}", json(view));
    }

    @Test
    void aMinimalViewWithAnUnknownTypeKeepsItsV1JsonShape() throws Exception {
        Punishment punishment = new Punishment(
            "p-min", 9, null, null, PunishmentIssuerKind.STAFF, Instant.ofEpochMilli(1_600_000_000_000L), null,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), null);

        PunishmentView view = TestPunishmentViews.of(punishment, List.of(), Map.of(), TestPunishmentViews.ENDED);

        assertEquals("{\"id\":\"p-min\",\"issuerName\":\"Unknown Staff\",\"issued\":\"2020-09-13T12:26:40.000Z\","
            + "\"typeOrdinal\":9,\"type\":\"Unknown\",\"modifications\":[],\"notes\":[],\"evidence\":[],"
            + "\"attachedTicketIds\":[],\"data\":{\"active\":false,\"isAppealable\":false}}", json(view));
    }

    @Test
    void theDetailShapeAppendsThePlayer() throws Exception {
        PunishmentView view = TestPunishmentViews.of(fullyPopulatedPunishment(), TYPES, ISSUERS, STANDING)
            .withPlayer("uuid-1", "PlayerOne");

        assertEquals(FULL_JSON + ",\"playerUuid\":\"uuid-1\",\"playerName\":\"PlayerOne\"}", json(view));
    }

    private static String json(PunishmentView view) throws Exception {
        return ApplicationJson.MAPPER.writeValueAsString(view);
    }

    private static Punishment fullyPopulatedPunishment() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reason", "x-ray");
        data.put("severity", "regular");

        PunishmentModification extension = new PunishmentModification(
            "mod-1", "DURATION_CHANGE", Instant.ofEpochMilli(1_600_000_050_000L), null, "staff-1",
            "extended", 7_200_000L, "ticket-9", Map.of("duration", "temporary"));
        PunishmentModification pardon = new PunishmentModification(
            "mod-2", "MANUAL_PARDON", Instant.ofEpochMilli(1_600_000_055_000L), null, null,
            "", null, null, null);
        PunishmentNote note = new PunishmentNote(
            "note-1", "manual note", Instant.ofEpochMilli(1_600_000_060_000L), "Console", null);
        PunishmentEvidence file = new PunishmentEvidence(
            "screenshot", "https://example.com/e.png", "FILE", null, "staff-1",
            Instant.ofEpochMilli(1_600_000_070_000L), "e.png", "image/png", 2048L);
        PunishmentEvidence link = new PunishmentEvidence(
            null, "https://example.com/v", "url", null, null,
            Instant.ofEpochMilli(1_600_000_075_000L), null, null, null);

        return new Punishment(
            "p-1", 3, null, "staff-1", PunishmentIssuerKind.STAFF, Instant.ofEpochMilli(1_600_000_000_000L),
            Instant.ofEpochMilli(1_600_000_010_000L),
            new ArrayList<>(List.of(extension, pardon)), new ArrayList<>(List.of(note)),
            new ArrayList<>(List.of(file, link)), new ArrayList<>(List.of("ticket-1", "ticket-2")), data);
    }
}
