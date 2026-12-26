package gg.modl.minecraft.api.http.request;

import gg.modl.minecraft.api.TextCut;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class CreateTicketRequest {
    String type;
    @Nullable String creatorUuid, automatedSource, creatorName, subject, description, reportedPlayerUuid, reportedPlayerName, priority, createdServer;
    @Nullable List<String> chatMessages, tags;
    @Nullable String replayUrl;
    List<String> voiceClipIds;

    @Builder
    private CreateTicketRequest(String type, @Nullable String creatorUuid, @Nullable String automatedSource,
                                @Nullable String creatorName, @Nullable String subject, @Nullable String description,
                                @Nullable String reportedPlayerUuid, @Nullable String reportedPlayerName,
                                @Nullable String priority, @Nullable String createdServer,
                                @Nullable List<String> chatMessages, @Nullable List<String> tags,
                                @Nullable String replayUrl, @Nullable List<String> voiceClipIds) {
        this.type = type;
        this.creatorUuid = creatorUuid;
        this.automatedSource = automatedSource;
        this.creatorName = creatorName;
        this.subject = subject;
        this.description = description;
        this.reportedPlayerUuid = reportedPlayerUuid;
        this.reportedPlayerName = reportedPlayerName;
        this.priority = priority;
        this.createdServer = createdServer == null ? null : TextCut.cut(createdServer, TicketLimits.CREATED_SERVER);
        this.chatMessages = chatMessages;
        this.tags = tags;
        this.replayUrl = replayUrl;
        this.voiceClipIds = voiceClipIds == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(voiceClipIds));
    }
}
