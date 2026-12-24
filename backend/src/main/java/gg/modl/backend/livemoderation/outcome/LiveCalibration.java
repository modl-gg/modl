package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class LiveCalibration {
    private final ScreeningSettingsService screening;
    private final LiveModelConnection liveModel;
    private final LiveRuleCompiler rules;

    public LiveCalibration(ScreeningSettingsService screening, LiveModelConnection liveModel, LiveRuleCompiler rules) {
        this.screening = screening;
        this.liveModel = liveModel;
        this.rules = rules;
    }

    public String fingerprint(LiveModerationSettings settings) {
        Optional<ScreeningConnection> screen = screening.state().ready();
        String screenPart = screen.map(connection -> connection.kind().name() + "|" + connection.baseUrl().getHost() + "|"
            + (connection.model() == null ? "" : connection.model())).orElse("none");
        String thresholds = effectiveThresholds(screen.map(ScreeningConnection::kind).orElse(ScreeningKind.NONE), settings.screen());
        return CapabilityDigest.of(screenPart, liveModel.fingerprint(), thresholds, Integer.toString(settings.screen().windowSeconds()),
            rules.compiled(settings.rules()).revision());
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
