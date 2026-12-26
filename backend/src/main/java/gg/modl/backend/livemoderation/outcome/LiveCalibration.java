package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
public class LiveCalibration {
    private final ScreeningSettingsService screening;
    private final LiveModelConnection liveModel;
    private final LiveRuleCompiler rules;
    private final AIModerationSettingsService aiSettings;
    private final AiPunishmentEligibility eligibility;
    private final InstanceContext instanceContext;

    public LiveCalibration(ScreeningSettingsService screening, LiveModelConnection liveModel, LiveRuleCompiler rules,
                           AIModerationSettingsService aiSettings, AiPunishmentEligibility eligibility, InstanceContext instanceContext) {
        this.screening = screening;
        this.liveModel = liveModel;
        this.rules = rules;
        this.aiSettings = aiSettings;
        this.eligibility = eligibility;
        this.instanceContext = instanceContext;
    }

    public String fingerprint(LiveModerationSettings settings) {
        Optional<ScreeningConnection> screen = screening.state().ready();
        String screenPart = screen.map(connection -> CapabilityDigest.of(connection.kind().name(), connection.baseUrl().toString(),
            Objects.requireNonNullElse(connection.model(), ""))).orElse("");
        String thresholds = effectiveThresholds(screen.map(ScreeningConnection::kind).orElse(ScreeningKind.NONE), settings.screen());
        return CapabilityDigest.of(screenPart, liveModel.fingerprint(), thresholds, Integer.toString(settings.screen().windowSeconds()),
            rules.compiled(settings.rules()).revision(), offeredTypes());
    }

    private String offeredTypes() {
        Server server = instanceContext.instance();
        return CapabilityDigest.of(eligibility.offered(server, aiSettings.getAIModerationSettings(server)).stream()
            .sorted(Comparator.comparing(AIPunishmentConfig::getId))
            .flatMap(type -> Stream.of(type.getId(), type.getName(), type.getAiDescription()))
            .map(part -> Objects.requireNonNullElse(part, ""))
            .toArray(String[]::new));
    }

    public String fingerprint(LiveModerationSettings settings, EpisodeSource source) {
        return switch (source) {
            case CHAT -> fingerprint(settings);
            case VOICE -> CapabilityDigest.of(EpisodeSource.VOICE.name(), fingerprint(settings));
        };
    }

    static String effectiveThresholds(ScreeningKind kind, LiveScreenPolicy screen) {
        return ScreeningCatalog.categories(kind).stream()
            .sorted()
            .map(category -> category + "=" + screen.thresholdFor(category))
            .collect(Collectors.joining(","));
    }
}
