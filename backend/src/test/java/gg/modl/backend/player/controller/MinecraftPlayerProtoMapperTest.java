package gg.modl.backend.player.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.MuteStanding;
import gg.modl.backend.punishment.dto.response.AutomatedReview;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.dto.response.PunishmentEvidenceView;
import gg.modl.backend.punishment.dto.response.PunishmentModificationView;
import gg.modl.backend.player.dto.response.PlayerAccountView;
import gg.modl.backend.punishment.dto.response.PunishmentNoteView;
import gg.modl.backend.punishment.dto.response.PunishmentStanding;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.view.TestPunishmentViews;
import gg.modl.proto.modl.v1.MuteChannel;
import gg.modl.proto.modl.v1.PunishmentResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import gg.modl.backend.punishment.controller.PunishmentEntryProto;

public class MinecraftPlayerProtoMapperTest {
    private static final Instant ISSUED = Instant.ofEpochMilli(1_777_777_777_000L);
    private static final Instant ROLLED_BACK = ISSUED.plusSeconds(60);

    @Test
    void anAccountPunishmentCarriesItsActiveFlagAndItsModifications() {
        PunishmentView enforced = view(Map.of(), List.of(), new PunishmentStanding(true, null, false, MuteStanding.NONE));
        PunishmentView rolledBack = view(Map.of("active", true),
            List.of(new PunishmentModificationView("modification", "ROLLBACK", ROLLED_BACK, "Admin", "", null, null,
                null, null)), new PunishmentStanding(false, null, false, MuteStanding.NONE));

        List<PunishmentResponse> punishments = MinecraftPlayerProtoMapper
            .toPlayerProfileResponse(accountOf(enforced, rolledBack))
            .getProfile()
            .getPunishmentsList();

        assertTrue(punishments.getFirst().getActive());
        assertEquals(0, punishments.getFirst().getModificationsCount());
        assertFalse(punishments.get(1).getActive());
        assertEquals("ROLLBACK", punishments.get(1).getModifications(0).getType());
        assertEquals(ROLLED_BACK.toEpochMilli(), punishments.get(1).getModifications(0).getDate());
    }

    @Test
    void anAccountPunishmentCarriesTheFieldsThePluginReads() {
        PunishmentView view = view(
            Map.of(
                "reason", "x-ray",
                "severity", "regular",
                "status", "Unstarted",
                "altBlocking", true,
                "wipeAfterExpiry", true,
                "enforcementCategory", "BAN"),
            List.of(), new PunishmentStanding(false, Instant.ofEpochMilli(1_800_000_000_000L), true, MuteStanding.NONE));

        PunishmentResponse response = account(view);

        assertTrue(response.getIsAppealable());
        assertEquals(1_800_000_000_000L, response.getExpires());
        assertEquals("x-ray", response.getReason());
        assertEquals("regular", response.getSeverity());
        assertEquals("Unstarted", response.getStatus());
        assertTrue(response.getUnstarted());
        assertTrue(response.getAltBlocking());
        assertTrue(response.getStatWiping());
        assertEquals("BAN", response.getEffectiveCategory());
    }

    @Test
    void aMuteCarriesItsEnforcedChannelsAndTheStaffVoiceChoiceApart() {
        PunishmentView muted = view(Map.of("enforcementCategory", "MUTE"), List.of(),
            new PunishmentStanding(true, null, false, new MuteStanding(new MuteChannels(true, false), true)));

        PunishmentResponse response = account(muted);

        assertEquals(List.of(MuteChannel.MUTE_CHANNEL_CHAT), response.getChannelsList());
        assertTrue(response.hasVoiceMute());
        assertTrue(response.getVoiceMute());
        assertFalse(account(view(Map.of(), List.of(), TestPunishmentViews.ENDED)).hasVoiceMute());
    }

    @Test
    void absentValuesStayUnset() {
        PunishmentResponse response = account(view(Map.of("enforcementCategory", "NONE"), List.of(), TestPunishmentViews.ENDED));

        assertFalse(response.hasExpires());
        assertFalse(response.hasReason());
        assertFalse(response.hasSeverity());
        assertFalse(response.hasStatus());
        assertFalse(response.hasEffectiveCategory());
        assertFalse(response.getIsAppealable());
        assertFalse(response.getAltBlocking());
        assertFalse(response.getStatWiping());
        assertFalse(response.getUnstarted());
    }

    @Test
    void anAccountPunishmentCarriesItsNotesAndEvidenceLikeTheHistoryPages() {
        PunishmentView view = new PunishmentView("punishment", "Mod", ISSUED, ISSUED, 2, "Ban", List.of(),
            List.of(new PunishmentNoteView("note", "staff only", "Admin", ROLLED_BACK, "staff-1")),
            List.of(new PunishmentEvidenceView(null, "https://example.com/evidence.png", "url", "Admin", ROLLED_BACK,
                null, null, null, "staff-1")),
            List.of(), Map.of(), null, null, TestPunishmentViews.ENDED, AutomatedReview.NONE);

        PunishmentResponse response = account(view);

        assertEquals("staff only", response.getNotes(0).getText());
        assertEquals("Admin", response.getNotes(0).getIssuerName());
        assertEquals(ROLLED_BACK.toEpochMilli(), response.getNotes(0).getDate());
        assertEquals("https://example.com/evidence.png", response.getEvidence(0).getUrl());
        assertEquals(ROLLED_BACK.toEpochMilli(), response.getEvidence(0).getUploadedAt());
        assertFalse(response.getNotes(0).hasIssuerId());
        assertFalse(response.getEvidence(0).hasUploadedById());
    }

    @Test
    void modificationDetailsStayOutOfTheAccount() {
        PunishmentView view = new PunishmentView("punishment", "Mod", ISSUED, ISSUED, 2, "Ban",
            List.of(new PunishmentModificationView("modification", "MANUAL_PARDON", ROLLED_BACK, "Admin", "internal",
                null, Map.of("secret", "detail"), "staff-1", "ticket-1")),
            List.of(), List.of(), List.of(), Map.of(), null, null, TestPunishmentViews.ENDED, AutomatedReview.NONE);

        PunishmentResponse response = account(view);

        assertFalse(response.hasReason());
        assertFalse(response.getModifications(0).hasIssuerName());
        assertFalse(response.getModifications(0).hasIssuerId());
        assertFalse(response.getModifications(0).hasData());
        assertFalse(response.getModifications(0).hasAppealTicketId());
        assertEquals("", response.getModifications(0).getReason());
    }

    @Test
    void aStaffModificationCarriesItsStoredReason() {
        PunishmentModification pardon = new PunishmentModification(
            "modification", "MANUAL_PARDON", ROLLED_BACK, "Admin", null, "Appeal accepted", null, null, null);
        Punishment punishment = new Punishment(
            "punishment", 2, null, "staff-1", PunishmentIssuerKind.STAFF, ISSUED, ISSUED,
            new ArrayList<>(List.of(pardon)), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new LinkedHashMap<>());

        PunishmentView view = TestPunishmentViews.of(punishment, List.of());

        assertEquals("Appeal accepted",
            PunishmentEntryProto.modification(view.modifications().getFirst()).getReason());
    }

    private static PunishmentResponse account(PunishmentView view) {
        return MinecraftPlayerProtoMapper.toPlayerProfileResponse(accountOf(view))
            .getProfile()
            .getPunishments(0);
    }

    public static PlayerAccountView accountOf(PunishmentView... punishments) {
        return new PlayerAccountView("player", "11111111-2222-3333-4444-555555555555", List.of(), List.of(), List.of(),
            List.of(punishments), null, null, null);
    }

    private static PunishmentView view(Map<String, Object> data, List<PunishmentModificationView> modifications,
                                       PunishmentStanding standing) {
        return new PunishmentView("punishment", "Mod", ISSUED, ISSUED, 2, "Ban",
            modifications, List.of(), List.of(), List.of(), data, null, null, standing, AutomatedReview.NONE);
    }
}
