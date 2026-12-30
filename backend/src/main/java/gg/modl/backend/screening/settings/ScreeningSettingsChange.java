package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityAudit;
import gg.modl.backend.screening.settings.ScreeningSettings.StoredScreeningConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

record ScreeningSettingsChange(ScreeningSettings before, ScreeningSettings after) {
    Optional<String> describeConnection() {
        List<String> parts = new ArrayList<>();
        CapabilityAudit.valuePart("kind", kindOf(before), kindOf(after)).ifPresent(parts::add);
        StoredScreeningConnection moderationBefore = connection(before, ScreeningCatalog.MODERATION_API);
        StoredScreeningConnection moderationAfter = connection(after, ScreeningCatalog.MODERATION_API);
        CapabilityAudit.keyPart(moderationBefore.apiKey(), moderationAfter.apiKey()).map(part -> "moderation " + part).ifPresent(parts::add);
        StoredScreeningConnection guardBefore = connection(before, ScreeningCatalog.GUARD_MODEL);
        StoredScreeningConnection guardAfter = connection(after, ScreeningCatalog.GUARD_MODEL);
        CapabilityAudit.valuePart("guard base URL", guardBefore.baseUrl(), guardAfter.baseUrl()).ifPresent(parts::add);
        CapabilityAudit.keyPart(guardBefore.apiKey(), guardAfter.apiKey()).map(part -> "guard " + part).ifPresent(parts::add);
        CapabilityAudit.valuePart("guard model", guardBefore.model(), guardAfter.model()).ifPresent(parts::add);
        CapabilityAudit.valuePart("AI model", connection(before, ScreeningCatalog.AI_MODEL).model(),
            connection(after, ScreeningCatalog.AI_MODEL).model()).ifPresent(parts::add);
        parts.addAll(acknowledged());
        return CapabilityAudit.sentence("Changed the screening connection", parts);
    }

    private static ScreeningKind kindOf(ScreeningSettings settings) {
        return ScreeningKind.ofProvider(settings.activeProvider());
    }

    private static StoredScreeningConnection connection(ScreeningSettings settings, ScreeningProvider provider) {
        return settings.connection(provider.id()).orElse(StoredScreeningConnection.EMPTY);
    }

    Optional<String> describeSettings() {
        List<String> parts = new ArrayList<>();
        if (!before.effectiveLimits().equals(after.effectiveLimits())) {
            parts.add("changed the usage limits");
        }
        parts.addAll(acknowledged());
        return CapabilityAudit.sentence("Changed the screening settings", parts);
    }

    private List<String> acknowledged() {
        return after.effectiveAcknowledgements().addedSince(before.effectiveAcknowledgements()).stream()
            .map(added -> "acknowledged the " + added.description() + " warning")
            .toList();
    }
}
