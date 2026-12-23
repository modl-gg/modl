package gg.modl.backend.settings.service;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.data.SettingsType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class AIModerationSettingsService {
    private static final FieldChanges<AIModerationSettings> CHANGES =
        FieldChanges.<AIModerationSettings>summarizedAs("Changed AI moderation settings: ")
            .compare("AI review", AIModerationSettings::isEnableAIReview)
            .compare("automated actions", AIModerationSettings::isEnableAutomatedActions)
            .compare("AI punishment types", AIModerationSettingsService::enabledTypeIds)
            .compare("AI punishment descriptions", AIModerationSettingsService::descriptions)
            .compare("report transcription", AIModerationSettings::getReportTranscription)
            .compare("voice report analysis", AIModerationSettings::isAnalyzeVoiceReports)
            .compare("automated actions from voice", AIModerationSettings::isAllowAutomatedActionsFromVoice)
            .build();

    private final SettingsDocumentService documentService;
    private final VersionedSettingsSupport<AIModerationSettings> support;
    private final AiPunishmentEligibility eligibility;
    private final PanelActionAuditor auditor;

    public AIModerationSettingsService(SettingsDocumentService settingsDocumentService, AiPunishmentEligibility eligibility,
                                       PanelActionAuditor auditor) {
        this.documentService = settingsDocumentService;
        this.eligibility = eligibility;
        this.auditor = auditor;
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.AI_MODERATION, this::mapToAIModerationSettings,
            data -> codec().decodeForWrite(data));
    }

    public VersionedSettings<AIModerationSettings> updateAIModerationSettings(
        Server server,
        @Nullable String actorEmail,
        long expectedVersion,
        AIModerationSettings newSettings
    ) {
        return updateAIModerationSettings(server, actorEmail, expectedVersion, newSettings, null);
    }

    public VersionedSettings<AIModerationSettings> updateAIModerationSettings(
        Server server,
        @Nullable String actorEmail,
        long expectedVersion,
        AIModerationSettings newSettings,
        @Nullable Boolean allowAutomatedActionsFromVoice
    ) {
        Map<String, AIModerationSettings.AIPunishmentConfig> configs =
            AiPunishmentConfigKeys.keyedByOrdinal(newSettings.getAiPunishmentConfigs());
        return change(server, actorEmail, expectedVersion, current -> {
            eligibility.requireEligible(server, current.getAiPunishmentConfigs(), configs);
            return current.withPolicy(newSettings.isEnableAIReview(), newSettings.isEnableAutomatedActions(), configs,
                Objects.requireNonNullElse(allowAutomatedActionsFromVoice, current.isAllowAutomatedActionsFromVoice()));
        });
    }

    public VersionedSettings<AIModerationSettings> updateDataFlow(
        Server server,
        @Nullable String actorEmail,
        long expectedVersion,
        @Nullable ReportTranscriptionMode reportTranscription,
        @Nullable Boolean analyzeVoiceReports
    ) {
        return change(server, actorEmail, expectedVersion, current -> current.withDataFlow(
            Objects.requireNonNullElse(reportTranscription, current.getReportTranscription()),
            Objects.requireNonNullElse(analyzeVoiceReports, current.isAnalyzeVoiceReports())));
    }

    private VersionedSettings<AIModerationSettings> change(Server server, @Nullable String actorEmail, long expectedVersion,
                                                           UnaryOperator<AIModerationSettings> update) {
        return support.change(server, expectedVersion, current -> codec().encode(update.apply(mapToAIModerationSettings(current))),
            write -> CHANGES.summary(write.before(), write.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary))).after();
    }

    public void forgetPunishmentTypes(Server server, Set<Integer> ordinals) {
        if (ordinals.isEmpty()) {
            return;
        }
        Set<String> keys = ordinals.stream().map(AiPunishmentConfigKeys::keyOf).collect(Collectors.toSet());
        documentService.inOneUnit(() -> {
            if (configs(getAIModerationSettings(server)).keySet().stream().anyMatch(keys::contains)) {
                support.updateLatest(server, current -> codec().encode(without(mapToAIModerationSettings(current), keys)));
            }
            return null;
        });
    }

    private static AIModerationSettings without(AIModerationSettings settings, Set<String> keys) {
        Map<String, AIModerationSettings.AIPunishmentConfig> remaining = new LinkedHashMap<>(configs(settings));
        remaining.keySet().removeAll(keys);
        return settings.withPolicy(settings.isEnableAIReview(), settings.isEnableAutomatedActions(), remaining,
            settings.isAllowAutomatedActionsFromVoice());
    }

    private static SortedSet<String> enabledTypeIds(AIModerationSettings settings) {
        return configs(settings).values().stream()
            .filter(Objects::nonNull)
            .filter(AIModerationSettings.AIPunishmentConfig::isEnabled)
            .map(AIModerationSettings.AIPunishmentConfig::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Map<String, String> descriptions(AIModerationSettings settings) {
        Map<String, String> descriptions = new TreeMap<>();
        configs(settings).forEach((key, config) -> descriptions.put(key, config == null ? "" : Objects.toString(config.getAiDescription(), "")));
        return descriptions;
    }

    private static Map<String, AIModerationSettings.AIPunishmentConfig> configs(AIModerationSettings settings) {
        Map<String, AIModerationSettings.AIPunishmentConfig> configs = settings.getAiPunishmentConfigs();
        return configs == null ? Map.of() : configs;
    }

    public AIModerationSettings getAIModerationSettings(Server server) {
        return support.get(server);
    }

    public VersionedSettings<AIModerationSettings> getAIModerationSettingsState(Server server) {
        return support.state(server);
    }

    private AIModerationSettings mapToAIModerationSettings(Map<String, Object> data) {
        return codec().decode(data);
    }

    private SettingsCodec<AIModerationSettings> codec() {
        return SettingsCodec.of(AIModerationSettings.class, AIModerationSettings::defaults);
    }
}
