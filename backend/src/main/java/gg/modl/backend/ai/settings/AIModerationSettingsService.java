package gg.modl.backend.ai.settings;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import java.util.LinkedHashMap;
import java.util.List;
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
    private final VoiceReportReadiness voiceReadiness;

    public AIModerationSettingsService(SettingsDocumentService settingsDocumentService, AiPunishmentEligibility eligibility,
                                       PanelActionAuditor auditor, VoiceReportReadiness voiceReadiness) {
        this.documentService = settingsDocumentService;
        this.eligibility = eligibility;
        this.auditor = auditor;
        this.voiceReadiness = voiceReadiness;
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.AI_MODERATION, this::mapToAIModerationSettings,
            data -> codec().decodeForWrite(data));
    }

    public VersionedSettings<AIModerationSettings> update(Server server, @Nullable String actorEmail, long expectedVersion,
                                                          SettingsFieldGroup group, AiModerationSettingsChange change) {
        return update(server, actorEmail, expectedVersion, group, change, List.of());
    }

    public VersionedSettings<AIModerationSettings> update(Server server, @Nullable String actorEmail, long expectedVersion,
                                                          SettingsFieldGroup group, AiModerationSettingsChange change,
                                                          List<AcknowledgementInput> acknowledgements) {
        AiModerationField.requireWithin(group, change);
        if (!acknowledgements.isEmpty() && (group != SettingsFieldGroup.DATA_FLOW || actorEmail == null)) {
            throw SettingsFailures.fieldOutsideGroup("acknowledgements");
        }
        AiModerationSettingsChange keyed = keyedByOrdinal(change);
        VersionedSettings<AIModerationSettings> saved = documentService.inOneUnit(() -> {
            SettingsWrite<AIModerationSettings> write = support.change(server, expectedVersion, stored -> {
                AIModerationSettings current = mapToAIModerationSettings(stored);
                AIModerationSettings next = AiModerationField.merged(group, current, keyed);
                eligibility.requireEligible(server, current.getAiPunishmentConfigs(), next.getAiPunishmentConfigs());
                VoiceReportSettingsRule.requireReady(current, next, group, voiceReadiness, acknowledgements);
                return codec().encode(next);
            }, written -> AiModerationField.CHANGES.summary(written.before(), written.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary)));
            if (actorEmail != null && !acknowledgements.isEmpty()) {
                voiceReadiness.acknowledge(actorEmail, acknowledgements);
            }
            return write.after();
        });
        return named(server, saved);
    }

    private static AiModerationSettingsChange keyedByOrdinal(AiModerationSettingsChange change) {
        Map<String, AIModerationSettings.AIPunishmentConfig> configs = change.aiPunishmentConfigs();
        return configs == null ? change
            : change.toBuilder().aiPunishmentConfigs(AiPunishmentConfigKeys.keyedByOrdinal(configs)).build();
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

    public VoiceReportReadiness voiceReadiness() {
        return voiceReadiness;
    }

    public AIModerationSettings getAIModerationSettings(Server server) {
        return named(server, support.get(server));
    }

    public VersionedSettings<AIModerationSettings> getAIModerationSettingsState(Server server) {
        return named(server, support.state(server));
    }

    private VersionedSettings<AIModerationSettings> named(Server server, VersionedSettings<AIModerationSettings> state) {
        return new VersionedSettings<>(named(server, state.data()), state.version(), state.updatedAt());
    }

    private AIModerationSettings named(Server server, AIModerationSettings settings) {
        return settings.toBuilder().aiPunishmentConfigs(eligibility.named(server, settings.getAiPunishmentConfigs())).build();
    }

    private AIModerationSettings mapToAIModerationSettings(Map<String, Object> data) {
        return codec().decode(data);
    }

    private SettingsCodec<AIModerationSettings> codec() {
        return SettingsCodec.withoutDefaults(AIModerationSettings.class, AIModerationSettings::defaults);
    }
}
