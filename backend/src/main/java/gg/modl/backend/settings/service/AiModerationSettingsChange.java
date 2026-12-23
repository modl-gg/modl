package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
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
    Map<String, @Valid AIPunishmentConfig> aiPunishmentConfigs,
    @Nullable Boolean allowAutomatedActionsFromVoice,
    @Nullable ReportTranscriptionMode reportTranscription,
    @Nullable Boolean analyzeVoiceReports
) {
    public AiModerationSettingsChange {
        aiPunishmentConfigs = aiPunishmentConfigs == null ? Map.of() : aiPunishmentConfigs;
    }
}
