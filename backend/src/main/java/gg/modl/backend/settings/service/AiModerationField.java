package gg.modl.backend.settings.service;

import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.AIModerationSettings.AIModerationSettingsBuilder;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public enum AiModerationField {
    AI_REVIEW(SettingsFieldGroup.POLICY, "AI review", AIModerationSettings::isEnableAIReview,
        change -> change.enableAIReview() != null,
        (settings, change) -> whenSent(change.enableAIReview(), settings::enableAIReview)),
    AUTOMATED_ACTIONS(SettingsFieldGroup.POLICY, "automated actions", AIModerationSettings::isEnableAutomatedActions,
        change -> change.enableAutomatedActions() != null,
        (settings, change) -> whenSent(change.enableAutomatedActions(), settings::enableAutomatedActions)),
    AI_PUNISHMENT_TYPES(SettingsFieldGroup.POLICY, "AI punishment types", AiModerationField::enabledTypeIds,
        change -> change.aiPunishmentConfigs() != null,
        (settings, change) -> whenSent(change.aiPunishmentConfigs(), settings::aiPunishmentConfigs)),
    AUTOMATED_ACTIONS_FROM_VOICE(SettingsFieldGroup.POLICY, "automated actions from voice",
        AIModerationSettings::isAllowAutomatedActionsFromVoice,
        change -> change.allowAutomatedActionsFromVoice() != null,
        (settings, change) -> whenSent(change.allowAutomatedActionsFromVoice(), settings::allowAutomatedActionsFromVoice)),
    REPORT_TRANSCRIPTION(SettingsFieldGroup.DATA_FLOW, "report transcription", AIModerationSettings::getReportTranscription,
        change -> change.reportTranscription() != null,
        (settings, change) -> whenSent(change.reportTranscription(), settings::reportTranscription)),
    VOICE_REPORT_ANALYSIS(SettingsFieldGroup.DATA_FLOW, "voice report analysis", AIModerationSettings::isAnalyzeVoiceReports,
        change -> change.analyzeVoiceReports() != null,
        (settings, change) -> whenSent(change.analyzeVoiceReports(), settings::analyzeVoiceReports));

    static final FieldChanges<AIModerationSettings> CHANGES = changes();

    private final SettingsFieldGroup group;
    private final String label;
    private final Function<AIModerationSettings, @Nullable Object> stored;
    private final Predicate<AiModerationSettingsChange> requested;
    private final BiConsumer<AIModerationSettingsBuilder, AiModerationSettingsChange> merge;

    AiModerationField(SettingsFieldGroup group, String label, Function<AIModerationSettings, @Nullable Object> stored,
                      Predicate<AiModerationSettingsChange> requested,
                      BiConsumer<AIModerationSettingsBuilder, AiModerationSettingsChange> merge) {
        this.group = group;
        this.label = label;
        this.stored = stored;
        this.requested = requested;
        this.merge = merge;
    }

    public SettingsFieldGroup group() {
        return group;
    }

    public String label() {
        return label;
    }

    static void requireWithin(SettingsFieldGroup group, AiModerationSettingsChange change) {
        for (AiModerationField field : values()) {
            if (field.group != group && field.requested.test(change)) {
                throw SettingsFailures.fieldOutsideGroup(field.label);
            }
        }
    }

    static AIModerationSettings merged(SettingsFieldGroup group, AIModerationSettings current, AiModerationSettingsChange change) {
        AIModerationSettingsBuilder settings = current.toBuilder();
        for (AiModerationField field : values()) {
            if (field.group == group) {
                field.merge.accept(settings, change);
            }
        }
        return settings.build();
    }

    private static <T> void whenSent(@Nullable T value, Consumer<T> apply) {
        if (value != null) {
            apply.accept(value);
        }
    }

    static Map<String, AIPunishmentConfig> configs(AIModerationSettings settings) {
        Map<String, AIPunishmentConfig> configs = settings.getAiPunishmentConfigs();
        return configs == null ? Map.of() : configs;
    }

    private static SortedSet<String> enabledTypeIds(AIModerationSettings settings) {
        return configs(settings).values().stream()
            .filter(Objects::nonNull)
            .filter(AIPunishmentConfig::isEnabled)
            .map(AIPunishmentConfig::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Map<String, String> descriptions(AIModerationSettings settings) {
        Map<String, String> descriptions = new TreeMap<>();
        configs(settings).forEach((key, config) ->
            descriptions.put(key, config == null ? "" : Objects.toString(config.getAiDescription(), "")));
        return descriptions;
    }

    private static FieldChanges<AIModerationSettings> changes() {
        FieldChanges.Builder<AIModerationSettings> builder = FieldChanges.summarizedAs("Changed AI moderation settings: ");
        for (AiModerationField field : values()) {
            builder.compare(field.label, field.stored);
            if (field == AI_PUNISHMENT_TYPES) {
                builder.compare("AI punishment descriptions", AiModerationField::descriptions);
            }
        }
        return builder.build();
    }
}
