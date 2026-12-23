package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.CapabilityAudit;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettings.StoredTranscriptionConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

record TranscriptionSettingsChange(TranscriptionSettings before, TranscriptionSettings after) {
    Optional<String> describeConnection(TranscriptionProviderDefinition provider) {
        StoredTranscriptionConnection previous = before.connection(provider.id()).orElse(StoredTranscriptionConnection.EMPTY);
        StoredTranscriptionConnection next = after.connection(provider.id()).orElse(StoredTranscriptionConnection.EMPTY);
        List<String> parts = new ArrayList<>();
        CapabilityAudit.valuePart("base URL", previous.baseUrl(), next.baseUrl()).ifPresent(parts::add);
        CapabilityAudit.keyPart(previous.apiKey(), next.apiKey()).ifPresent(parts::add);
        CapabilityAudit.valuePart("model", previous.model(), next.model()).ifPresent(parts::add);
        if (!previous.languages().equals(next.languages())) {
            parts.add(next.languages().isEmpty() ? "languages removed" : "languages set to " + String.join(", ", next.languages()));
        }
        if (activated(provider)) {
            parts.add("made the active provider");
        }
        parts.addAll(acknowledged());
        return CapabilityAudit.sentence("Changed the " + provider.displayName() + " transcription connection", parts);
    }

    Optional<String> describeSettings(@Nullable TranscriptionProviderDefinition activated) {
        List<String> parts = new ArrayList<>();
        if (!Objects.equals(before.activeProvider(), after.activeProvider())) {
            parts.add(activated == null ? "turned transcription off" : "made " + activated.displayName() + " the active provider");
        }
        if (!before.effectiveLimits().equals(after.effectiveLimits()) || !before.effectiveLiveLimits().equals(after.effectiveLiveLimits())) {
            parts.add("changed the usage limits");
        }
        if (!before.effectivePrices().equals(after.effectivePrices())) {
            parts.add("changed the prices");
        }
        if (!before.hintTerms().equals(after.hintTerms())) {
            parts.add("changed the hint terms");
        }
        parts.addAll(acknowledged());
        return CapabilityAudit.sentence("Changed the transcription settings", parts);
    }

    private List<String> acknowledged() {
        return after.effectiveAcknowledgements().addedSince(before.effectiveAcknowledgements()).stream()
            .map(added -> "acknowledged the " + added.description() + " warning")
            .toList();
    }

    boolean removed(String providerId) {
        return before.connection(providerId).isPresent() && after.connection(providerId).isEmpty();
    }

    private boolean activated(TranscriptionProviderDefinition provider) {
        return provider.id().equals(after.activeProvider()) && !provider.id().equals(before.activeProvider());
    }
}
