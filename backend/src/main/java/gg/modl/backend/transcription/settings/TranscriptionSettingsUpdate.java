package gg.modl.backend.transcription.settings;

import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record TranscriptionSettingsUpdate(@Nullable String activeProvider, @Nullable TranscriptionLimitsWrite limits,
                                          List<AcknowledgementInput> acknowledgements, @Nullable List<String> hintTerms) {
    public TranscriptionSettingsUpdate {
        acknowledgements = List.copyOf(acknowledgements);
        hintTerms = hintTerms == null ? null : List.copyOf(hintTerms);
    }
}
