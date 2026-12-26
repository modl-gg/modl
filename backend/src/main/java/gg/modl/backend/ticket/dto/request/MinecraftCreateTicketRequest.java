package gg.modl.backend.ticket.dto.request;

import gg.modl.backend.infrastructure.validation.RegExpConstants;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.minecraft.replay.settings.ReplayAnticheatName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import java.util.List;

public record MinecraftCreateTicketRequest(
    @Nullable @Pattern(regexp = RegExpConstants.UUID) String creatorUuid,
    @Nullable @Pattern(regexp = RegExpConstants.MINECRAFT_USERNAME) @Size(max = RequestValidationLimits.LOG_USERNAME_MAX_LENGTH) String creatorName,
    @NotBlank String type,
    @Nullable @Size(max = RequestValidationLimits.TICKET_SUBJECT_MAX_LENGTH) String subject,
    @Nullable @Size(max = RequestValidationLimits.TICKET_DESCRIPTION_MAX_LENGTH) String description,
    @Nullable @Pattern(regexp = RegExpConstants.UUID) String reportedPlayerUuid,
    @Nullable @Pattern(regexp = RegExpConstants.MINECRAFT_USERNAME) @Size(max = RequestValidationLimits.LOG_USERNAME_MAX_LENGTH) String reportedPlayerName,
    @Nullable @Size(max = RequestValidationLimits.MC_TICKET_CHAT_MESSAGES_MAX_ENTRIES) List<@Size(max = RequestValidationLimits.CHAT_LOG_MESSAGE_MAX_LENGTH) String> chatMessages,
    @Nullable @Size(max = RequestValidationLimits.TICKET_TAGS_MAX_ENTRIES) List<@Size(max = RequestValidationLimits.TICKET_TAG_MAX_LENGTH) String> tags,
    @Nullable String priority,
    @Nullable @Size(max = RequestValidationLimits.MC_CREATE_TICKET_SERVER_MAX_LENGTH) String createdServer,
    @Nullable @Size(max = RequestValidationLimits.MC_CREATE_TICKET_REPLAY_URL_MAX_LENGTH) String replayUrl,
    @Nullable @Size(min = 1, max = ReplayAnticheatName.MAX_LENGTH) String automatedSource
) {
}
