package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;

@Value
@Builder
public class TicketRequest {
    String automatedSource;
    String type;
    String subject;
    String description;
    String reportedPlayerUuid;
    String reportedPlayerName;
    String priority;
    String createdServer;
    @Nullable String replayUrl;

    public CreateTicketRequest toCreateTicketRequest() {
        return CreateTicketRequest.builder()
                .automatedSource(automatedSource)
                .type(type)
                .subject(subject)
                .description(description)
                .reportedPlayerUuid(reportedPlayerUuid)
                .reportedPlayerName(reportedPlayerName)
                .priority(priority)
                .createdServer(createdServer)
                .tags(listOf())
                .replayUrl(replayUrl)
                .build();
    }
}
