package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityAudit;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

record ScreeningSettingsChange(ScreeningSettings before, ScreeningSettings after) {
    Optional<String> describeConnection() {
        List<String> parts = new ArrayList<>();
        CapabilityAudit.valuePart("kind", before.effectiveKind(), after.effectiveKind()).ifPresent(parts::add);
        CapabilityAudit.keyPart(before.moderationApiKey(), after.moderationApiKey()).map(part -> "moderation " + part).ifPresent(parts::add);
        CapabilityAudit.valuePart("guard base URL", before.guardBaseUrl(), after.guardBaseUrl()).ifPresent(parts::add);
        CapabilityAudit.keyPart(before.guardKey(), after.guardKey()).map(part -> "guard " + part).ifPresent(parts::add);
        CapabilityAudit.valuePart("guard model", before.guardModel(), after.guardModel()).ifPresent(parts::add);
        return CapabilityAudit.sentence("Changed the screening connection", parts);
    }

    Optional<String> describeSettings() {
        List<String> parts = new ArrayList<>();
        if (!before.effectiveLimits().equals(after.effectiveLimits())) {
            parts.add("changed the usage limits");
        }
        for (AcknowledgementKind kind : after.effectiveAcknowledgements().addedSince(before.effectiveAcknowledgements())) {
            parts.add("acknowledged the " + kind.description() + " warning");
        }
        return CapabilityAudit.sentence("Changed the screening settings", parts);
    }
}
