package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.Evidence;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.api.http.response.RecentPunishmentsResponse;
import gg.modl.proto.modl.v1.MuteChannel;
import gg.modl.proto.modl.v1.PunishmentEvidence;
import gg.modl.proto.modl.v1.PunishmentModification;
import gg.modl.proto.modl.v1.PunishmentNote;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentProtoMapperTest {
    private static final long ISSUED_AT = 1_776_735_408_919L;

    @Test
    void theDetailCarriesTheServerStateAndEpochDates() {
        gg.modl.proto.modl.v1.PunishmentDetailResponse proto = gg.modl.proto.modl.v1.PunishmentDetailResponse.newBuilder()
                .setStatus(200)
                .setPunishment(gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.newBuilder()
                        .setId("ABCDEFGH")
                        .setIssuedAt(ISSUED_AT)
                        .setStartedAt(ISSUED_AT + 1_000L)
                        .setActive(false)
                        .setExpiresAt(ISSUED_AT + 60_000L))
                .build();

        PunishmentDetailResponse.PunishmentDetail detail = PunishmentProtoMapper.toDetailResponse(proto).getPunishment();

        assertEquals(Instant.ofEpochMilli(ISSUED_AT), detail.getIssued());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT + 1_000L), detail.getStarted());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT + 60_000L), detail.getExpires());
        assertFalse(detail.isActive());
    }

    @Test
    void aDetailFromAnOlderBackendIsReadFromItsStructs() {
        Map<String, Object> note = new LinkedHashMap<>();
        note.put("text", "Repeated spam");
        note.put("date", (double) ISSUED_AT);
        note.put("issuerName", "Mod");
        note.put("issuerId", "staff-1");
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("type", "file");
        evidence.put("url", "https://panel.example/v1/storage/objects/modl_instance/evidence/a.png");
        evidence.put("uploadedBy", "Mod");
        evidence.put("uploadedAt", "2026-04-21T01:36:48.919Z");
        evidence.put("fileName", "a.png");
        evidence.put("fileSize", 2048.0);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reason", "Spam");
        gg.modl.proto.modl.v1.PunishmentDetailResponse proto = gg.modl.proto.modl.v1.PunishmentDetailResponse.newBuilder()
                .setStatus(200)
                .setPunishment(gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.newBuilder()
                        .setId("ABCDEFGH")
                        .setIssuerName("Mod")
                        .setType("Chat Abuse")
                        .setTypeOrdinal(8)
                        .setIssuedAt(ISSUED_AT)
                        .setStartedAt(ISSUED_AT)
                        .setActive(true)
                        .setData(ProtoConversions.mapToStruct(data))
                        .addNotes(ProtoConversions.mapToStruct(note))
                        .addEvidence(ProtoConversions.mapToStruct(evidence))
                        .addAttachedTicketIds("TICKET-1"))
                .build();

        Punishment punishment = PunishmentProtoMapper.toDetailResponse(proto).getPunishment().toPunishment();

        assertEquals("ABCDEFGH", punishment.getId());
        assertEquals(8, punishment.getTypeOrdinal());
        assertEquals("Chat Abuse", punishment.getTypeName());
        assertEquals("Spam", punishment.getIssuedReason());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT), punishment.getStarted());
        Note mappedNote = punishment.getNotes().get(0);
        assertEquals("Repeated spam", mappedNote.getText());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT), mappedNote.getDate());
        assertEquals("staff-1", mappedNote.getIssuerId());
        Evidence mappedEvidence = punishment.getEvidence().get(0);
        assertEquals("file", mappedEvidence.getType());
        assertEquals("a.png", mappedEvidence.getFileName());
        assertEquals(Long.valueOf(2048L), mappedEvidence.getFileSize());
        assertEquals(Instant.ofEpochMilli(1_776_735_408_919L), mappedEvidence.getUploadedAt());
        assertEquals(Collections.singletonList("TICKET-1"), punishment.getAttachedTicketIds());
    }

    @Test
    void theTypedEntriesWinOverTheStructsWhenTheBackendSendsBoth() {
        Map<String, Object> legacyNote = new LinkedHashMap<>();
        legacyNote.put("text", "legacy note");
        legacyNote.put("issuerName", "Legacy");
        Map<String, Object> legacyModification = new LinkedHashMap<>();
        legacyModification.put("type", "MANUAL_PARDON");
        legacyModification.put("issuerName", "Legacy");
        Map<String, Object> legacyEvidence = new LinkedHashMap<>();
        legacyEvidence.put("type", "url");
        legacyEvidence.put("url", "https://legacy.example/e");
        gg.modl.proto.modl.v1.PunishmentDetailResponse proto = gg.modl.proto.modl.v1.PunishmentDetailResponse.newBuilder()
                .setStatus(200)
                .setPunishment(gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.newBuilder()
                        .setId("ABCDEFGH")
                        .setIssuedAt(ISSUED_AT)
                        .addModifications(ProtoConversions.mapToStruct(legacyModification))
                        .addNotes(ProtoConversions.mapToStruct(legacyNote))
                        .addEvidence(ProtoConversions.mapToStruct(legacyEvidence))
                        .addModificationEntries(PunishmentModification.newBuilder()
                                .setId("mod-1")
                                .setType("MANUAL_DURATION_CHANGE")
                                .setDate(ISSUED_AT + 5_000L)
                                .setIssuerName("Senior Mod")
                                .setIssuerId("staff-1")
                                .setReason("Shortened after appeal")
                                .setAppealTicketId("ticket-9")
                                .setEffectiveDuration(3_600_000L))
                        .addNoteEntries(PunishmentNote.newBuilder()
                                .setId("note-1")
                                .setText("Repeated spam")
                                .setDate(ISSUED_AT)
                                .setIssuerName("Mod")
                                .setIssuerId("staff-2"))
                        .addEvidenceEntries(PunishmentEvidence.newBuilder()
                                .setType("file")
                                .setUrl("https://panel.example/e.png")
                                .setUploadedBy("Mod")
                                .setUploadedById("staff-3")
                                .setUploadedAt(ISSUED_AT + 9_000L)
                                .setFileName("e.png")
                                .setFileSize(2048L)))
                .build();

        PunishmentDetailResponse.PunishmentDetail detail = PunishmentProtoMapper.toDetailResponse(proto).getPunishment();

        assertEquals(1, detail.getModifications().size());
        Modification modification = detail.getModifications().get(0);
        assertEquals(Modification.Type.MANUAL_DURATION_CHANGE, modification.getType());
        assertEquals("Senior Mod", modification.getIssuer());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT + 5_000L), modification.getIssued());
        assertEquals(Long.valueOf(3_600_000L), modification.getEffectiveDuration());
        assertEquals("Shortened after appeal", modification.getReason());
        assertEquals("staff-1", modification.getIssuerId());
        assertEquals("ticket-9", modification.getAppealTicketId());
        assertEquals(1, detail.getNotes().size());
        Note note = detail.getNotes().get(0);
        assertEquals("Repeated spam", note.getText());
        assertEquals("Mod", note.getIssuerName());
        assertEquals("staff-2", note.getIssuerId());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT), note.getDate());
        assertEquals(1, detail.getEvidence().size());
        Evidence evidence = detail.getEvidence().get(0);
        assertEquals("https://panel.example/e.png", evidence.getUrl());
        assertEquals("e.png", evidence.getFileName());
        assertEquals(Long.valueOf(2048L), evidence.getFileSize());
        assertEquals(Instant.ofEpochMilli(ISSUED_AT + 9_000L), evidence.getUploadedAt());
    }

    @Test
    void anUnstartedPermanentDetailHasNoStartOrExpiry() {
        gg.modl.proto.modl.v1.PunishmentDetailResponse proto = gg.modl.proto.modl.v1.PunishmentDetailResponse.newBuilder()
                .setStatus(200)
                .setPunishment(gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.newBuilder()
                        .setId("ABCDEFGH")
                        .setIssuedAt(ISSUED_AT)
                        .setActive(true))
                .build();

        PunishmentDetailResponse.PunishmentDetail detail = PunishmentProtoMapper.toDetailResponse(proto).getPunishment();

        assertNull(detail.getStarted());
        assertNull(detail.getExpires());
        assertTrue(detail.isActive());
    }

    @Test
    void aDetailKeepsItsChannelsVoiceChoiceAndCategory() {
        Punishment muted = PunishmentProtoMapper.toDetailResponse(detail(detailEntry()
                .addChannels(MuteChannel.MUTE_CHANNEL_CHAT).addChannels(MuteChannel.MUTE_CHANNEL_VOICE)
                .setVoiceMute(true).setEffectiveCategory("MUTE"))).getPunishment().toPunishment();
        Punishment unspecified = PunishmentProtoMapper.toDetailResponse(detail(detailEntry())).getPunishment().toPunishment();

        assertEquals(Arrays.asList(MuteSlot.CHAT, MuteSlot.VOICE), muted.getChannels());
        assertEquals(Boolean.TRUE, muted.getVoiceChoice());
        assertEquals(EnforcementCategory.MUTE, muted.getCategory());
        assertTrue(muted.isMuteType());
        assertNull(unspecified.getVoiceChoice());
        assertNull(unspecified.getCategory());
    }

    @Test
    void aRecentPunishmentKeepsItsChannelsVoiceChoiceAndCategory() {
        RecentPunishmentsResponse recent = PunishmentProtoMapper.toRecentResponse(
                gg.modl.proto.modl.v1.RecentPunishmentsResponse.newBuilder()
                        .addPunishments(recentEntry().addChannels(MuteChannel.MUTE_CHANNEL_CHAT).setVoiceMute(false)
                                .setEffectiveCategory("MUTE"))
                        .addPunishments(recentEntry())
                        .build());

        RecentPunishmentsResponse.RecentPunishment chatOnly = recent.getPunishments().get(0);
        assertEquals(Collections.singletonList(MuteSlot.CHAT), chatOnly.getChannels());
        assertEquals(Boolean.FALSE, chatOnly.getVoiceChoice());
        assertEquals(EnforcementCategory.MUTE, chatOnly.getCategory());
        assertNull(recent.getPunishments().get(1).getVoiceChoice());
        assertNull(recent.getPunishments().get(1).getCategory());
    }

    private static gg.modl.proto.modl.v1.RecentPunishmentsResponse.RecentPunishment.Builder recentEntry() {
        return gg.modl.proto.modl.v1.RecentPunishmentsResponse.RecentPunishment.newBuilder()
                .setId("ABCDEFGH").setIssued(ISSUED_AT);
    }

    private static gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.Builder detailEntry() {
        return gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.newBuilder()
                .setId("ABCDEFGH").setIssuedAt(ISSUED_AT);
    }

    private static gg.modl.proto.modl.v1.PunishmentDetailResponse detail(
            gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.Builder entry) {
        return gg.modl.proto.modl.v1.PunishmentDetailResponse.newBuilder().setStatus(200).setPunishment(entry).build();
    }
}
