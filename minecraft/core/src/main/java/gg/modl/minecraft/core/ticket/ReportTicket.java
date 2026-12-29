package gg.modl.minecraft.core.ticket;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.core.chat.ReportChatLog;
import gg.modl.minecraft.core.evidence.EvidenceCapture;
import lombok.Builder;
import lombok.Singular;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@Value
@Builder
public class ReportTicket {
    private static final String TAG = "report";

    AbstractPlayer reporter;
    AbstractPlayer target;
    boolean chatReport;
    @Nullable String subject;
    @Nullable String reason;
    @Nullable String details;
    @Nullable ReportChatLog chatLog;
    @Nullable String createdServer;
    @Singular List<String> tags;
    @With @Builder.Default EvidenceCapture evidence = EvidenceCapture.NONE;

    public TicketKind kind() {
        return isChat() ? TicketKind.CHAT_REPORT : TicketKind.REPORT;
    }

    public CreateTicketRequest toRequest() {
        return CreateTicketRequest.builder()
                .creatorUuid(reporter.getUuid().toString())
                .creatorName(reporter.getUsername())
                .type(kind().ticketType())
                .subject(subject != null ? subject : defaultSubject())
                .description(description())
                .reportedPlayerUuid(target.getUuid().toString())
                .reportedPlayerName(target.getUsername())
                .priority(TicketKind.PRIORITY)
                .createdServer(createdServer)
                .chatMessages(chatMessages())
                .tags(allTags())
                .replayUrl(evidence.getReplayId())
                .voiceClipIds(evidence.getVoiceClipIds())
                .build();
    }

    private String defaultSubject() {
        return (isChat() ? "Chat Report: " : "Player Report: ") + target.getUsername();
    }

    private List<String> allTags() {
        List<String> all = new ArrayList<>(tags.size() + 1);
        all.add(TAG);
        all.addAll(tags);
        return all;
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
