package gg.modl.backend.ticket.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import gg.modl.backend.ticket.dto.response.PlayerTicketResponse;
import gg.modl.proto.modl.v1.PlayerTicketItem;
import gg.modl.proto.modl.v1.PlayerTicketsResponse;
import gg.modl.proto.modl.v1.PublicTicketReply;
import gg.modl.proto.modl.v1.TicketAssignees;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class PanelTicketProtoMapperTest {
    private static final Instant CREATED = Instant.ofEpochMilli(1_700_000_000_123L);

    @Test
    void playerTicketsMapEveryFieldIntoTheProtobufItem() {
        PlayerTicketsResponse response = PanelTicketProtoMapper.toPlayerTicketsResponse(List.of(new PlayerTicketResponse(
            "PLAYER-1", "Cheating", "open", "player", CREATED, "Reporter", "11111111-2222-3333-4444-555555555555",
            "Cheater", "66666666-7777-8888-9999-000000000000", true, List.of("hacks"), List.of("amy", "bob"))));

        assertEquals(1, response.getTicketsCount());
        PlayerTicketItem item = response.getTickets(0);
        assertEquals("PLAYER-1", item.getId());
        assertEquals("Cheating", item.getSubject());
        assertEquals("open", item.getStatus());
        assertEquals("player", item.getType());
        assertEquals(1_700_000_000L, item.getCreated().getSeconds());
        assertEquals(123_000_000, item.getCreated().getNanos());
        assertEquals("Reporter", item.getCreatorName());
        assertEquals("11111111-2222-3333-4444-555555555555", item.getCreatorUuid());
        assertEquals("Cheater", item.getReportedPlayer());
        assertEquals("66666666-7777-8888-9999-000000000000", item.getReportedPlayerUuid());
        assertTrue(item.getLocked());
        assertEquals(List.of("hacks"), item.getTagsList());
        assertEquals(List.of("amy", "bob"), item.getAssignedToList());
    }

    @Test
    void publicRepliesCarryNoCreatorIdentifierWhilePanelRepliesDo() {
        TicketReply reply = TicketReply.builder()
            .id("reply-1")
            .name("Reporter")
            .content("hello")
            .type("player")
            .created(CREATED)
            .creatorIdentifier("browser-1")
            .build();

        assertEquals("browser-1", PanelTicketProtoMapper.toPublicTicketReply(reply).getCreatorIdentifier());
        assertEquals("browser-1", PanelTicketProtoMapper.toTicketReply(reply).getCreatorIdentifier());

        PublicTicketReply anonymousPublic = PanelTicketProtoMapper.toAnonymousPublicTicketReply(reply);
        gg.modl.proto.modl.v1.TicketReply anonymous = PanelTicketProtoMapper.toAnonymousTicketReply(reply);
        assertEquals("", anonymousPublic.getCreatorIdentifier());
        assertEquals("", anonymous.getCreatorIdentifier());
        assertEquals("hello", anonymousPublic.getContent());
        assertEquals("hello", anonymous.getContent());
        assertEquals("browser-1", reply.getCreatorIdentifier());
    }

    @Test
    void absentOptionalFieldsStayUnset() {
        PlayerTicketItem item = PanelTicketProtoMapper.toPlayerTicketsResponse(List.of(new PlayerTicketResponse(
            "SUPPORT-1", null, "closed", "support", CREATED, null, null, null, null, false, List.of(), List.of())))
            .getTickets(0);

        assertFalse(item.hasSubject());
        assertFalse(item.hasCreatorName());
        assertFalse(item.hasCreatorUuid());
        assertFalse(item.hasReportedPlayer());
        assertFalse(item.hasReportedPlayerUuid());
        assertFalse(item.getLocked());
        assertTrue(item.hasCreated());
    }

    @Test
    void updateWithoutAssigneesLeavesThemUntouched() {
        UpdateTicketRequest command = PanelTicketProtoMapper.fromUpdateTicketRequest(
            gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder().setLocked(true).build(), "amy");

        assertNull(command.assignedTo());
    }

    @Test
    void updateWithEmptyAssigneesClearsThem() {
        UpdateTicketRequest command = PanelTicketProtoMapper.fromUpdateTicketRequest(
            gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder()
                .setAssignees(TicketAssignees.getDefaultInstance()).build(), "amy");

        assertEquals(List.of(), command.assignedTo());
    }

    @Test
    void updateWithAssigneesCarriesTheNames() {
        UpdateTicketRequest command = PanelTicketProtoMapper.fromUpdateTicketRequest(
            gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder()
                .setAssignees(TicketAssignees.newBuilder().addNames("amy").addNames("bob")).build(), "amy");

        assertEquals(List.of("amy", "bob"), command.assignedTo());
    }

    @Test
    void moreThanTwentyAssigneesAreRefused() throws ValidationException {
        Validator validator = ValidatorFactory.newBuilder().build();
        gg.modl.proto.modl.v1.UpdateTicketRequest twenty = gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder()
            .setAssignees(TicketAssignees.newBuilder().addAllNames(Collections.nCopies(20, "amy"))).build();
        gg.modl.proto.modl.v1.UpdateTicketRequest twentyOne = gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder()
            .setAssignees(TicketAssignees.newBuilder().addAllNames(Collections.nCopies(21, "amy"))).build();

        assertTrue(validator.validate(twenty).isSuccess());
        assertFalse(validator.validate(twentyOne).isSuccess());
    }
}
