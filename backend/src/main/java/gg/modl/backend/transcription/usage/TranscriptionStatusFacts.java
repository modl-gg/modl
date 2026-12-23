package gg.modl.backend.transcription.usage;

import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.status.StatusContributor;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusItem;
import gg.modl.backend.status.StatusSection;
import gg.modl.backend.transcription.settings.TranscriptionConnectionState;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptionStatusFacts implements StatusContributor {
    private final TranscriptionSettingsService settings;
    private final TranscriptionUsage usage;

    @Override
    public StatusSection section() {
        return StatusSection.TRANSCRIPTION;
    }

    @Override
    public List<StatusFact> facts() {
        return List.of(provider(), budget());
    }

    private StatusFact provider() {
        TranscriptionConnectionState state = settings.state();
        if (state.readiness() == Readiness.NOT_CONFIGURED) {
            return StatusItem.TRANSCRIPTION_PROVIDER.ok("off");
        }
        String name = state.provider() == null ? "configured provider" : state.provider().displayName();
        if (state.readiness() != Readiness.READY) {
            return StatusItem.TRANSCRIPTION_PROVIDER.problem(name + " is not ready: " + readiness(state.readiness()));
        }
        if (settings.usable().isEmpty()) {
            return StatusItem.TRANSCRIPTION_PROVIDER.warning(name + " waits for the training acknowledgement");
        }
        return StatusItem.TRANSCRIPTION_PROVIDER.ok(name);
    }

    private StatusFact budget() {
        TranscriptionUsageLimits limits = settings.settings().effectiveLimits();
        long usedMinutes = Math.ceilDiv(usage.secondsUsed(TranscriptionLane.REPORT, UsageWindow.DAY), 60L);
        String value = usedMinutes + " of " + limits.minutesPerDay() + " minutes";
        return usedMinutes >= limits.minutesPerDay() ? StatusItem.TRANSCRIPTION_BUDGET.warning(value)
            : StatusItem.TRANSCRIPTION_BUDGET.ok(value);
    }

    private static String readiness(Readiness readiness) {
        return readiness.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
