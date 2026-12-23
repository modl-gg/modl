package gg.modl.backend.settings.service;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.data.SettingsType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class AIModerationSettingsService {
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

    public VersionedSettings<AIModerationSettings> update(Server server, @Nullable String actorEmail, long expectedVersion,
                                                          SettingsFieldGroup group, AiModerationSettingsChange change) {
        AiModerationField.requireWithin(group, change);
        AiModerationSettingsChange keyed = change.toBuilder()
            .aiPunishmentConfigs(AiPunishmentConfigKeys.keyedByOrdinal(change.aiPunishmentConfigs()))
            .build();
        return support.change(server, expectedVersion, stored -> {
            AIModerationSettings current = mapToAIModerationSettings(stored);
            AIModerationSettings next = AiModerationField.merged(group, current, keyed);
            eligibility.requireEligible(server, current.getAiPunishmentConfigs(), next.getAiPunishmentConfigs());
            return codec().encode(next);
        }, write -> AiModerationField.CHANGES.summary(write.before(), write.after().data())
            .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary))).after();
    }

    public void forgetPunishmentTypes(Server server, Set<Integer> ordinals) {
        if (ordinals.isEmpty()) {
            return;
        }
        Set<String> keys = ordinals.stream().map(AiPunishmentConfigKeys::keyOf).collect(Collectors.toSet());
        documentService.inOneUnit(() -> {
            if (AiModerationField.configs(getAIModerationSettings(server)).keySet().stream().anyMatch(keys::contains)) {
                support.updateLatest(server, current -> codec().encode(without(mapToAIModerationSettings(current), keys)));
            }
            return null;
        });
    }

    private static AIModerationSettings without(AIModerationSettings settings, Set<String> keys) {
        Map<String, AIModerationSettings.AIPunishmentConfig> remaining = new LinkedHashMap<>(AiModerationField.configs(settings));
        remaining.keySet().removeAll(keys);
        return settings.toBuilder().aiPunishmentConfigs(remaining).build();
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
