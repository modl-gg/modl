package gg.modl.backend.settings.acknowledgement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.SettingsFailures;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProcessingAcknowledgementsTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final AcceptedAcknowledgements ACCEPTED = AcceptedAcknowledgements.of(EnumSet.of(
        AcknowledgementKind.PROVIDER_TRAINING, AcknowledgementKind.REPORT_TRANSCRIPTION))
        .withSubjects(AcknowledgementKind.PROVIDER_TRAINING, provider -> provider.startsWith("trainer-"));

    @Test
    void aProviderAcknowledgementHoldsOnlyForThatProvider() {
        ProcessingAcknowledgements recorded = ProcessingAcknowledgements.NONE.with(List.of(training("trainer-a")), ACCEPTED, "Admin", NOW);

        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING, "trainer-a")).isTrue();
        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING, "trainer-b")).isFalse();
        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING)).isFalse();
    }

    @Test
    void eachSubjectIsRecordedOnceAndAddedOnce() {
        ProcessingAcknowledgements first = ProcessingAcknowledgements.NONE.with(List.of(training("trainer-a")), ACCEPTED, "Admin", NOW);
        ProcessingAcknowledgements second = first.with(List.of(training("trainer-a"), training("trainer-b")), ACCEPTED, "Other", NOW);

        assertThat(second.recorded()).hasSize(2);
        assertThat(second.find(AcknowledgementKind.PROVIDER_TRAINING, "trainer-a")).hasValueSatisfying(
            acknowledgement -> assertThat(acknowledgement.acknowledgedBy()).isEqualTo("Admin"));
        assertThat(second.addedSince(first)).extracting(ProcessingAcknowledgement::subject).containsExactly("trainer-b");
    }

    @Test
    void aKindOutsideThePageOrAMissingSubjectIsAnInvalidArgument() {
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.VOICE_EVIDENCE, 1)), "INVALID_ARGUMENT");
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, 1)), "INVALID_ARGUMENT");
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.REPORT_TRANSCRIPTION, 1, "trainer-a")), "INVALID_ARGUMENT");
        assertCode(List.of(new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, 1, "Not A Provider")), "INVALID_ARGUMENT");
    }

    @Test
    void aSubjectTheOwnerDoesNotKnowIsAnInvalidArgument() {
        assertCode(List.of(training("unknown")), "INVALID_ARGUMENT");
        assertThatThrownBy(() -> ProcessingAcknowledgements.NONE.with(List.of(training("trainer-a")),
            AcceptedAcknowledgements.of(EnumSet.of(AcknowledgementKind.PROVIDER_TRAINING)), "Admin", NOW))
            .isInstanceOf(ValidationException.class);
    }

    @Test
    void eachKindKeepsOnlyItsNewestAcknowledgements() {
        ProcessingAcknowledgements recorded = ProcessingAcknowledgements.NONE;
        for (int index = 0; index <= ProcessingAcknowledgements.MAX_PER_KIND; index++) {
            recorded = recorded.with(List.of(training("trainer-" + index)), ACCEPTED, "Admin", NOW.plusSeconds(index));
        }

        assertThat(recorded.recorded()).hasSize(ProcessingAcknowledgements.MAX_PER_KIND);
        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING, "trainer-0")).isFalse();
        assertThat(recorded.holds(AcknowledgementKind.PROVIDER_TRAINING, "trainer-" + ProcessingAcknowledgements.MAX_PER_KIND)).isTrue();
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
