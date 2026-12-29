package gg.modl.minecraft.core.ticket;

import gg.modl.minecraft.core.evidence.EvidenceCapture;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.request.TicketLimits;
import gg.modl.minecraft.core.http.proto.TicketProtoMapper;
import org.junit.jupiter.api.Test;
import gg.modl.minecraft.core.chat.ReportChatLog;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReportTicketTest {
    private static final AbstractPlayer REPORTER =
            new AbstractPlayer(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"), "Reporter", true);
    private static final AbstractPlayer TARGET =
            new AbstractPlayer(UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7"), "Target", true);
    private static final List<String> LOG_LINES = Arrays.asList("Target: ```", "Target: you are all useless");

    @Test
    void theChatLogTravelsOnlyAsChatMessages() {
        CreateTicketRequest request = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).chatReport(true)
                .reason("Toxicity").details("kept insulting")
                .chatLog(ReportChatLog.of(LOG_LINES))
                .build().toRequest();

        assertEquals(LOG_LINES, request.getChatMessages());
        assertEquals("Reason: Toxicity\nDetails: kept insulting", request.getDescription());
        for (String line : LOG_LINES) assertFalse(String.valueOf(request.getDescription()).contains(line));
    }

    @Test
    void theMenuAndTheCommandProduceTheSameChatReportShape() {
        CreateTicketRequest fromMenu = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).chatReport(true).reason("Toxicity")
                .chatLog(ReportChatLog.of(LOG_LINES)).createdServer("lobby")
                .build().toRequest();
        CreateTicketRequest fromCommand = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).chatReport(true)
                .chatLog(ReportChatLog.of(LOG_LINES)).createdServer("lobby")
                .build().toRequest();

        assertEquals("chat", fromMenu.getType());
        assertEquals(fromMenu.getType(), fromCommand.getType());
        assertEquals("Chat Report: Target", fromMenu.getSubject());
        assertEquals(fromMenu.getSubject(), fromCommand.getSubject());
        assertEquals(Collections.singletonList("report"), fromMenu.getTags());
        assertEquals(fromMenu.getTags(), fromCommand.getTags());
        assertEquals(fromMenu.getChatMessages(), fromCommand.getChatMessages());
        assertNull(fromCommand.getDescription());
    }

    @Test
    void anOwnSubjectAndFurtherTagsAreKept() {
        CreateTicketRequest request = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).subject("Hack report: Target").tag("cheating").details("fly")
                .build().toRequest();

        assertEquals("player", request.getType());
        assertEquals("Hack report: Target", request.getSubject());
        assertEquals(Arrays.asList("report", "cheating"), request.getTags());
        assertEquals("Details: fly", request.getDescription());
        assertEquals("normal", request.getPriority());
    }

    @Test
    void aLongServerNameFitsTheTicketWireContract() {
        StringBuilder serverName = new StringBuilder();
        for (int i = 0; i < 70; i++) serverName.append('s');

        CreateTicketRequest request = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).reason("Cheating").createdServer(serverName.toString())
                .build().toRequest();

        assertEquals(TicketLimits.CREATED_SERVER, TicketProtoMapper.toProto(request).getCreatedServer().length());
    }

    @Test
    void aReportWithAChatLogIsAChatReport() {
        CreateTicketRequest request = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).reason("Toxicity")
                .chatLog(ReportChatLog.of(LOG_LINES))
                .build().toRequest();

        assertEquals("chat", request.getType());
    }

    @Test
    void aGameplayReportIsAPlayerReportWithoutChatMessages() {
        CreateTicketRequest request = ReportTicket.builder()
                .reporter(REPORTER).target(TARGET).reason("Cheating").evidence(new EvidenceCapture("replay://abc", Collections.singletonList("clip-1")))
                .chatLog(ReportChatLog.empty())
                .build().toRequest();

        assertEquals("player", request.getType());
        assertEquals("Player Report: Target", request.getSubject());
        assertEquals("Reason: Cheating", request.getDescription());
        assertNull(request.getChatMessages());
        assertEquals(Collections.singletonList("report"), request.getTags());
        assertEquals("replay://abc", request.getReplayUrl());
        assertEquals(Collections.singletonList("clip-1"), request.getVoiceClipIds());
        assertEquals(REPORTER.getUuid().toString(), request.getCreatorUuid());
        assertEquals(TARGET.getUuid().toString(), request.getReportedPlayerUuid());
    }
}
