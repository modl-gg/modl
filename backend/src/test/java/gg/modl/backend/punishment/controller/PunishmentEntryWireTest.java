package gg.modl.backend.punishment.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;
import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import gg.modl.backend.player.controller.MinecraftPlayerProtoMapper;
import gg.modl.backend.player.controller.MinecraftPlayerProtoMapperTest;
import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.MuteStanding;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.punishment.dto.response.PunishmentStanding;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.view.TestPunishmentViews;
import gg.modl.proto.modl.v1.MuteChannel;
import gg.modl.proto.modl.v1.PunishmentDetailResponse;
import gg.modl.proto.modl.v1.PunishmentListEntry;
import gg.modl.proto.modl.v1.PunishmentResponse;
import gg.modl.proto.modl.v1.RecentPunishmentsResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class PunishmentEntryWireTest {
    private static final Instant ISSUED = Instant.ofEpochMilli(1_600_000_000_000L);
    private static final Instant MODIFIED = Instant.ofEpochMilli(1_600_000_050_000L);
    private static final Instant NOTED = Instant.ofEpochMilli(1_600_000_060_000L);
    private static final Instant UPLOADED = Instant.ofEpochMilli(1_600_000_070_000L);
    private static final Map<String, String> ISSUERS = Map.of(
        "staff-1", "Resolved Mod", "staff-2", "Note Mod", "staff-3", "Evidence Mod");

    private static final gg.modl.proto.modl.v1.PunishmentModification MODIFICATION =
        gg.modl.proto.modl.v1.PunishmentModification.newBuilder()
            .setId("mod-1")
            .setType("MANUAL_PARDON")
            .setDate(MODIFIED.toEpochMilli())
            .setIssuerName("Resolved Mod")
            .setIssuerId("staff-1")
            .setReason("Appeal accepted")
            .setEffectiveDuration(7_200_000L)
            .setAppealTicketId("ticket-9")
            .setData(Struct.newBuilder().putFields("duration", Value.newBuilder().setStringValue("temporary").build()))
            .build();
    private static final gg.modl.proto.modl.v1.PunishmentNote NOTE = gg.modl.proto.modl.v1.PunishmentNote.newBuilder()
        .setId("note-1")
        .setText("manual note")
        .setDate(NOTED.toEpochMilli())
        .setIssuerName("Note Mod")
        .setIssuerId("staff-2")
        .build();
    private static final gg.modl.proto.modl.v1.PunishmentEvidence EVIDENCE =
        gg.modl.proto.modl.v1.PunishmentEvidence.newBuilder()
            .setType("FILE")
            .setText("screenshot")
            .setUrl("https://example.com/e.png")
            .setUploadedBy("Evidence Mod")
            .setUploadedById("staff-3")
            .setUploadedAt(UPLOADED.toEpochMilli())
            .setFileName("e.png")
            .setFileType("image/png")
            .setFileSize(2048L)
            .build();

    @Test
    void theExpectedEntriesCoverEveryProtoField() {
        assertEveryFieldSet(MODIFICATION);
        assertEveryFieldSet(NOTE);
        assertEveryFieldSet(EVIDENCE);
    }

    @Test
    void theDetailCarriesEveryStoredFieldInItsTypedEntries() {
        PunishmentDetailResponse.PunishmentDetailEntry detail =
            MinecraftPunishmentProtoMapper.toPunishmentDetail(view());

        assertEquals(List.of(MODIFICATION), detail.getModificationEntriesList());
        assertEquals(List.of(NOTE), detail.getNoteEntriesList());
        assertEquals(List.of(EVIDENCE), detail.getEvidenceEntriesList());
    }

    @Test
    void theDetailKeepsTheReleasedStructShape() {
        PunishmentDetailResponse.PunishmentDetailEntry detail =
            MinecraftPunishmentProtoMapper.toPunishmentDetail(view());

        assertEquals(new TreeSet<>(Set.of("id", "type", "date", "issuerName", "reason", "effectiveDuration", "data")),
            new TreeSet<>(detail.getModifications(0).getFieldsMap().keySet()));
        assertEquals("Appeal accepted", detail.getModifications(0).getFieldsOrThrow("reason").getStringValue());
        assertEquals(MODIFIED.toString(), detail.getModifications(0).getFieldsOrThrow("date").getStringValue());
        assertEquals(new TreeSet<>(Set.of("id", "text", "issuerName", "date")),
            new TreeSet<>(detail.getNotes(0).getFieldsMap().keySet()));
        assertEquals(new TreeSet<>(Set.of("text", "url", "type", "uploadedBy", "uploadedAt", "fileName", "fileType",
                "fileSize")),
            new TreeSet<>(detail.getEvidence(0).getFieldsMap().keySet()));
        assertEquals(2048.0, detail.getEvidence(0).getFieldsOrThrow("fileSize").getNumberValue());
    }

    @Test
    void theRecentListCarriesEveryStoredField() {
        RecentPunishmentsResponse.RecentPunishment recent = MinecraftPunishmentProtoMapper.toRecentPunishment(view());

        assertEquals(List.of(MODIFICATION), recent.getModificationsList());
        assertEquals(List.of(NOTE), recent.getNotesList());
        assertEquals(List.of(EVIDENCE), recent.getEvidenceList());
    }

    @Test
    void theDetailAndTheRecentListCarryTheKindAndTheChannelsOfAMute() {
        Punishment stored = storedPunishment();
        stored.data().setEnforcementCategory(ResolvedCategory.MUTE);
        PunishmentView muted = TestPunishmentViews.of(stored, List.of(), ISSUERS, new PunishmentStanding(
            true, null, false, new MuteStanding(new MuteChannels(true, true), true)));

        PunishmentDetailResponse.PunishmentDetailEntry detail = MinecraftPunishmentProtoMapper.toPunishmentDetail(muted);
        RecentPunishmentsResponse.RecentPunishment recent = MinecraftPunishmentProtoMapper.toRecentPunishment(muted);

        assertEquals("MUTE", detail.getEffectiveCategory());
        assertEquals(List.of(MuteChannel.MUTE_CHANNEL_CHAT, MuteChannel.MUTE_CHANNEL_VOICE), detail.getChannelsList());
        assertTrue(detail.getVoiceMute());
        assertEquals("MUTE", recent.getEffectiveCategory());
        assertEquals(List.of(MuteChannel.MUTE_CHANNEL_CHAT, MuteChannel.MUTE_CHANNEL_VOICE), recent.getChannelsList());
        assertTrue(recent.getVoiceMute());
    }

    @Test
    void aPunishmentWithoutAKindOrAVoiceChoiceLeavesBothOut() {
        PunishmentDetailResponse.PunishmentDetailEntry detail = MinecraftPunishmentProtoMapper.toPunishmentDetail(view());
        RecentPunishmentsResponse.RecentPunishment recent = MinecraftPunishmentProtoMapper.toRecentPunishment(view());

        assertFalse(detail.hasEffectiveCategory());
        assertFalse(detail.hasVoiceMute());
        assertEquals(List.of(), detail.getChannelsList());
        assertFalse(recent.hasEffectiveCategory());
        assertFalse(recent.hasVoiceMute());
        assertEquals(List.of(), recent.getChannelsList());
    }

    @Test
    void thePunishmentHistoryCarriesEveryStoredField() {
        PunishmentListEntry entry = MinecraftPlayerProtoMapper.toPaginatedPunishmentsResponse(
                new PaginatedPunishmentsResult.Found(List.of(view()), 1, 1, false))
            .getPunishments(0);

        assertEquals(List.of(MODIFICATION), entry.getModificationsList());
        assertEquals(List.of(NOTE), entry.getNotesList());
        assertEquals(List.of(EVIDENCE), entry.getEvidenceList());
    }

    @Test
    void theAccountLeavesOutIssuerIdsAndModificationDetails() {
        PunishmentResponse account = MinecraftPlayerProtoMapper
            .toPlayerProfileResponse(MinecraftPlayerProtoMapperTest.accountOf(view()))
            .getProfile()
            .getPunishments(0);

        assertEquals(List.of(gg.modl.proto.modl.v1.PunishmentModification.newBuilder()
                .setId("mod-1")
                .setType("MANUAL_PARDON")
                .setDate(MODIFIED.toEpochMilli())
                .setEffectiveDuration(7_200_000L)
                .build()),
            account.getModificationsList());
        assertEquals(List.of(NOTE.toBuilder().clearIssuerId().build()), account.getNotesList());
        assertEquals(List.of(EVIDENCE.toBuilder().clearUploadedById().build()), account.getEvidenceList());
    }

    private static void assertEveryFieldSet(Message message) {
        List<String> unset = message.getDescriptorForType().getFields().stream()
            .filter(field -> !isSet(message, field))
            .map(FieldDescriptor::getName)
            .toList();
        assertEquals(List.of(), unset);
    }

    private static boolean isSet(Message message, FieldDescriptor field) {
        if (field.hasPresence()) {
            return message.hasField(field);
        }
        return !message.getField(field).equals(field.getDefaultValue());
    }

    private static PunishmentView view() {
        return TestPunishmentViews.of(storedPunishment(), List.of(), ISSUERS, TestPunishmentViews.ENDED);
    }

    static Punishment storedPunishment() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reason", "x-ray");
        PunishmentModification modification = new PunishmentModification(
            "mod-1", "MANUAL_PARDON", MODIFIED, null, "staff-1", "Appeal accepted", 7_200_000L, "ticket-9",
            Map.of("duration", "temporary"));
        PunishmentNote note = new PunishmentNote("note-1", "manual note", NOTED, null, "staff-2");
        PunishmentEvidence evidence = new PunishmentEvidence(
            "screenshot", "https://example.com/e.png", "FILE", null, "staff-3", UPLOADED, "e.png", "image/png", 2048L);
        return new Punishment(
            "p-1", 3, null, "staff-1", PunishmentIssuerKind.STAFF, ISSUED, ISSUED,
            new ArrayList<>(List.of(modification)), new ArrayList<>(List.of(note)),
            new ArrayList<>(List.of(evidence)), new ArrayList<>(List.of("ticket-1")), data);
    }
}
