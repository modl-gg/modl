package gg.modl.minecraft.core.service;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.core.evidence.EvidenceCapture;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;

import java.util.List;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;

@Value
@Builder
public class ReportTicket {
    private static final String TAG = "report";
    private static final String PRIORITY = "normal";

    AbstractPlayer reporter;
    AbstractPlayer target;
    boolean chatReport;
    @Nullable String reason;
    @Nullable String details;
    @Nullable ReportChatLog chatLog;
    @Nullable String createdServer;
    @With @Builder.Default EvidenceCapture evidence = EvidenceCapture.NONE;

    public TicketKind kind() {
        return isChat() ? TicketKind.CHAT_REPORT : TicketKind.REPORT;
    }

    public CreateTicketRequest toRequest() {
        List<String> chatMessages = chatMessages();
        boolean chat = isChat();
        return CreateTicketRequest.builder()
                .creatorUuid(reporter.getUuid().toString())
                .creatorName(reporter.getUsername())
                .type(chat ? "chat" : "player")
                .subject((chat ? "Chat Report: " : "Player Report: ") + target.getUsername())
                .description(description())
                .reportedPlayerUuid(target.getUuid().toString())
                .reportedPlayerName(target.getUsername())
                .priority(PRIORITY)
                .createdServer(createdServer)
                .chatMessages(chatMessages)
                .tags(listOf(TAG))
                .replayUrl(evidence.getReplayUrl())
                .voiceClipIds(evidence.getVoiceClipIds())
                .build();
    }

    private boolean isChat() {
        return chatReport || chatMessages() != null;
    }

    private @Nullable List<String> chatMessages() {
        ReportChatLog log = chatLog;
        return log == null || log.isEmpty() ? null : log.lines();
    }

    private @Nullable String description() {
        StringBuilder text = new StringBuilder();
        if (reason != null) text.append("Reason: ").append(reason);
        if (details != null) {
            if (text.length() > 0) text.append('\n');
            text.append("Details: ").append(details);
        }
        return text.length() == 0 ? null : text.toString();
    }
}
