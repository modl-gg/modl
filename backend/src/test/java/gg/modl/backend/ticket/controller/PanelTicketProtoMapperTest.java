package gg.modl.backend.ticket.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import gg.modl.backend.ticket.dto.response.PaginatedTicketsResponse;
import gg.modl.backend.ticket.dto.response.PlayerTicketResponse;
import gg.modl.proto.modl.v1.PlayerTicketItem;
import gg.modl.proto.modl.v1.PlayerTicketsResponse;
import gg.modl.proto.modl.v1.PublicTicketReply;
import gg.modl.proto.modl.v1.TicketAssignees;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
    void aVisitorSeesTheReplyWithItsAttachments() {
        TicketReply reply = TicketReply.builder()
            .id("reply-1")
            .name("Reporter")
            .content("hello")
            .type("player")
            .created(CREATED)
            .attachments(List.of(Map.of("url", "/v1/storage/objects/a.png")))
            .creatorIdentifier("browser-1")
            .build();

        PublicTicketReply shown = PublicTicketProtoMapper.toPublicReply(reply);

        assertEquals("reply-1", shown.getId());
        assertEquals("Reporter", shown.getName());
        assertEquals("hello", shown.getContent());
        assertEquals(1_700_000_000L, shown.getCreated().getSeconds());
        assertEquals("/v1/storage/objects/a.png", shown.getAttachments(0).getFieldsOrThrow("url").getStringValue());
        assertFalse(shown.toString().contains("browser-1"));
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
            gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder().setLocked(true).build(), new TicketAuthor("amy", null));

        assertNull(command.assignedTo());
    }

    @Test
    void updateWithEmptyAssigneesClearsThem() {
        UpdateTicketRequest command = PanelTicketProtoMapper.fromUpdateTicketRequest(
            gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder()
                .setAssignees(TicketAssignees.getDefaultInstance()).build(), new TicketAuthor("amy", null));

        assertEquals(List.of(), command.assignedTo());
    }

    @Test
    void updateWithAssigneesCarriesTheNames() {
        UpdateTicketRequest command = PanelTicketProtoMapper.fromUpdateTicketRequest(
            gg.modl.proto.modl.v1.UpdateTicketRequest.newBuilder()
                .setAssignees(TicketAssignees.newBuilder().addNames("amy").addNames("bob")).build(), new TicketAuthor("amy", null));

        assertEquals(List.of("amy", "bob"), command.assignedTo());
    }

    @Test
    void aBulkUpdateTellsNoChangeFromUnassignAll() {
        gg.modl.proto.modl.v1.BulkTicketUpdateRequest locked =
            gg.modl.proto.modl.v1.BulkTicketUpdateRequest.newBuilder().addTicketIds("A-1").setLocked(true).build();
        TicketAssignees names = TicketAssignees.newBuilder().addNames("Smith, Amy").addNames("bob").build();

        assertNull(PanelTicketProtoMapper.fromBulkTicketUpdateRequest(locked).assignees());
        assertEquals(List.of(), PanelTicketProtoMapper.fromBulkTicketUpdateRequest(
            locked.toBuilder().setAssignees(TicketAssignees.getDefaultInstance()).build()).assignees());
        assertEquals(List.of("Smith, Amy", "bob"), PanelTicketProtoMapper.fromBulkTicketUpdateRequest(
            locked.toBuilder().setAssignees(names).build()).assignees());
    }

    @Test
    void aSearchPageCarriesTheCounts() {
        gg.modl.proto.modl.v1.PaginatedTicketsResponse page = PanelTicketProtoMapper.toPaginatedTicketsResponse(
            new PaginatedTicketsResponse(List.of(), new PaginatedTicketsResponse.PaginationInfo(1, 1, 10, 0, false, false),
                new PaginatedTicketsResponse.FiltersInfo(null, "closed", null), 7, 3));

        assertEquals(7, page.getOpen());
        assertEquals(3, page.getClosed());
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
