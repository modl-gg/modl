package gg.modl.backend.ai.settings;

import gg.modl.backend.ai.settings.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder(toBuilder = true)
public record AiModerationSettingsChange(
    @Nullable Boolean enableAIReview,
    @Nullable Boolean enableAutomatedActions,
    @Size(max = RequestValidationLimits.AI_PUNISHMENT_CONFIGS_MAX_ENTRIES)
    @Nullable Map<String, @Valid AIPunishmentConfig> aiPunishmentConfigs,
    @Nullable Boolean allowAutomatedActionsFromVoice,
    @Nullable ReportTranscriptionMode reportTranscription,
    @Nullable Boolean analyzeVoiceReports
) {
}
