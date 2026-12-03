package gg.modl.backend.settings.service;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.SettingsType;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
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
            .build();

    private final VersionedSettingsSupport<AIModerationSettings> support;
    private final AiPunishmentEligibility eligibility;
    private final PanelActionAuditor auditor;

    public AIModerationSettingsService(SettingsDocumentService settingsDocumentService, AiPunishmentEligibility eligibility,
                                       PanelActionAuditor auditor) {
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
        Map<String, AIModerationSettings.AIPunishmentConfig> configs =
            AiPunishmentConfigKeys.keyedByOrdinal(newSettings.getAiPunishmentConfigs());
        eligibility.requireEligible(server, configs);
        AIModerationSettings toPersist = AIModerationSettings.builder()
            .enableAIReview(newSettings.isEnableAIReview())
            .enableAutomatedActions(newSettings.isEnableAutomatedActions())
            .aiPunishmentConfigs(configs)
            .build();

        Map<String, Object> encoded = codec().encode(toPersist);
        return support.change(server, expectedVersion, current -> encoded, write -> CHANGES.summary(write.before(), write.after().data())
            .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary))).after();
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
