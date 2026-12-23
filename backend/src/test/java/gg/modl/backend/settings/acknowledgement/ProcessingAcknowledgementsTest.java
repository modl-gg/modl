package gg.modl.backend.settings.acknowledgement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.SettingsFailures;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProcessingAcknowledgementsTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Set<AcknowledgementKind> ACCEPTED = EnumSet.of(AcknowledgementKind.PROVIDER_TRAINING,
        AcknowledgementKind.REPORT_TRANSCRIPTION);

    @Test
    void aProviderAcknowledgementHoldsOnlyForThatProvider() {
        ProcessingAcknowledgements recorded = ProcessingAcknowledgements.NONE.with(List.of(training("groq")), ACCEPTED, "Admin", NOW);

        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING, "groq")).isTrue();
        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING, "mistral")).isFalse();
        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING)).isFalse();
    }

    @Test
    void eachSubjectIsRecordedOnceAndAddedOnce() {
        ProcessingAcknowledgements first = ProcessingAcknowledgements.NONE.with(List.of(training("groq")), ACCEPTED, "Admin", NOW);
        ProcessingAcknowledgements second = first.with(List.of(training("groq"), training("mistral")), ACCEPTED, "Other", NOW);

        assertThat(second.recorded()).hasSize(2);
        assertThat(second.find(AcknowledgementKind.PROVIDER_TRAINING, "groq")).hasValueSatisfying(
            acknowledgement -> assertThat(acknowledgement.acknowledgedBy()).isEqualTo("Admin"));
        assertThat(second.addedSince(first)).extracting(ProcessingAcknowledgement::subject).containsExactly("mistral");
    }

    @Test
    void aKindOutsideThePageOrAMissingSubjectIsAnInvalidArgument() {
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.VOICE_EVIDENCE, 1)), "INVALID_ARGUMENT");
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, 1)), "INVALID_ARGUMENT");
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.REPORT_TRANSCRIPTION, 1, "groq")), "INVALID_ARGUMENT");
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, 1, "Not A Provider")), "INVALID_ARGUMENT");
    }

    @Test
    void onlyAStaleRevisionNeedsTheAcknowledgementAgain() {
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.REPORT_TRANSCRIPTION, 0)), SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
    }

    @Test
    void aRevisionNewerThanThePublishedTextIsAnInvalidArgument() {
        int published = AcknowledgementKind.REPORT_TRANSCRIPTION.textRevision();
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.REPORT_TRANSCRIPTION, published + 1)), "INVALID_ARGUMENT");
    }

    @Test
    void aRecordedAcknowledgementIsCurrentOnlyForThePublishedRevision() {
        int published = AcknowledgementKind.REPORT_TRANSCRIPTION.textRevision();

        assertThat(new ProcessingAcknowledgement(AcknowledgementKind.REPORT_TRANSCRIPTION, published, "Admin", 0, null).current()).isTrue();
        assertThat(new ProcessingAcknowledgement(AcknowledgementKind.REPORT_TRANSCRIPTION, published + 1, "Admin", 0, null).current())
            .isFalse();
    }

    private static AcknowledgementInput training(String provider) {
        return new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, AcknowledgementKind.PROVIDER_TRAINING.textRevision(), provider);
    }

    private static void assertCode(List<AcknowledgementInput> inputs, String code) {
        assertThatThrownBy(() -> ProcessingAcknowledgements.NONE.with(inputs, ACCEPTED, "Admin", NOW))
            .isInstanceOf(ValidationException.class)
            .hasFieldOrPropertyWithValue("machineCode", code);
    }
}
