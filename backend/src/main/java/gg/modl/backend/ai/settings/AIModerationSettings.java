package gg.modl.backend.ai.settings;

import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
public class AIModerationSettings {
    private boolean enableAIReview;
    private boolean enableAutomatedActions;
    @Builder.Default
    @Size(max = RequestValidationLimits.AI_PUNISHMENT_CONFIGS_MAX_ENTRIES)
    private Map<String, @Valid AIPunishmentConfig> aiPunishmentConfigs = new HashMap<>();
    @Builder.Default
    private ReportTranscriptionMode reportTranscription = ReportTranscriptionMode.OFF;
    private boolean analyzeVoiceReports;
    private boolean allowAutomatedActionsFromVoice;

    public AIModerationSettings(boolean enableAIReview, boolean enableAutomatedActions,
                                Map<String, AIPunishmentConfig> aiPunishmentConfigs,
                                @Nullable ReportTranscriptionMode reportTranscription, boolean analyzeVoiceReports,
                                boolean allowAutomatedActionsFromVoice) {
        this.enableAIReview = enableAIReview;
        this.enableAutomatedActions = enableAutomatedActions;
        this.aiPunishmentConfigs = aiPunishmentConfigs;
        this.reportTranscription = Objects.requireNonNullElse(reportTranscription, ReportTranscriptionMode.OFF);
        this.analyzeVoiceReports = analyzeVoiceReports;
        this.allowAutomatedActionsFromVoice = allowAutomatedActionsFromVoice;
    }

    public static AIModerationSettings defaults() {
        Map<String, AIPunishmentConfig> configs = new LinkedHashMap<>();
        configs.put("6", AIPunishmentConfig.builder()
            .id("6")
            .name("Chat Abuse")
            .aiDescription(
                "Chat abuse is the act of spamming, excessive profanity, abusive language, inappropriate topics or jokes, and misleading information")
            .enabled(true)
            .build());
        configs.put("7", AIPunishmentConfig.builder()
            .id("7")
            .name("Anti-Social")
            .aiDescription(
                "Anti-social behavior is the act of harassing, threatening, black-mailing, or otherwise abusing another player or group of players. This includes bigotry and other forms of discrimination against protected classes.")
            .enabled(true)
            .build());

        return AIModerationSettings.builder()
            .enableAIReview(false)
            .enableAutomatedActions(false)
            .aiPunishmentConfigs(configs)
            .build();
    }

    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AIPunishmentConfig {
        @NotBlank
        @Size(max = RequestValidationLimits.AI_PUNISHMENT_ID_MAX_LENGTH)
        private String id;
        @NotBlank
        @Size(max = RequestValidationLimits.AI_PUNISHMENT_NAME_MAX_LENGTH)
        private String name;
        @NotBlank
        @Size(max = RequestValidationLimits.AI_PUNISHMENT_DESCRIPTION_MAX_LENGTH)
        private String aiDescription;
        private boolean enabled;
    }
}
