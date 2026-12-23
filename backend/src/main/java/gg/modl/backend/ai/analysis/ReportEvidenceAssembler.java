package gg.modl.backend.ai.analysis;

import gg.modl.backend.ticket.data.Ticket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ReportEvidenceAssembler {
    private static final String REF_PREFIX = "L";

    public ReportEvidence assemble(Ticket ticket) {
        SpeakerHandles handles = SpeakerHandles.forSubject(ticket.getReportedPlayer());
        List<Ticket.ChatMessage> messages = ticket.getChatMessages() == null ? List.of() : ticket.getChatMessages();
        List<EvidenceLine> lines = new ArrayList<>();
        for (int index = 0; index < messages.size(); index++) {
            Ticket.ChatMessage message = messages.get(index);
            String content = message.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            lines.add(new ChatLineEvidence(REF_PREFIX + (lines.size() + 1), index, epochMillis(message.getTimestamp()),
                handles.handleOf(message.getSender()), content));
        }
        return new ReportEvidence(lines);
    }

    private static long epochMillis(@Nullable Instant timestamp) {
        return timestamp == null ? 0L : timestamp.toEpochMilli();
    }
}
