package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.screening.settings.ScreeningConnection;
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
        String thresholds = settings.screen().thresholds().entrySet().stream()
            .map(entry -> entry.getKey() + "=" + entry.getValue())
            .collect(Collectors.joining(","));
        return CapabilityDigest.of(screenPart, liveModel.fingerprint(), thresholds, Integer.toString(settings.screen().windowSeconds()),
            rules.compiled(settings.rules()).revision());
    }
}
