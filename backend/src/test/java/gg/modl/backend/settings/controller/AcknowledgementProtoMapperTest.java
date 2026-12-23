package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementInput;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class AcknowledgementProtoMapperTest {
    @Test
    void everyKindMapsBothWays() {
        for (AcknowledgementKind kind : AcknowledgementKind.values()) {
            assertThat(AcknowledgementProtoMapper.kind(AcknowledgementProtoMapper.toProto(kind))).isEqualTo(kind);
        }
    }

    @Test
    void anUnspecifiedKindIsAnInvalidArgument() {
        ProcessingAcknowledgementInput input = ProcessingAcknowledgementInput.newBuilder()
            .setKind(ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_UNSPECIFIED)
            .setTextRevision(1)
            .build();

        assertThatThrownBy(() -> AcknowledgementProtoMapper.toInputs(List.of(input)))
            .isInstanceOf(ValidationException.class)
            .hasFieldOrPropertyWithValue("machineCode", "INVALID_ARGUMENT");
    }

    @Test
    void theRequirementsCarryTheCurrentRevision() {
        assertThat(AcknowledgementProtoMapper.requirements(List.of(AcknowledgementKind.PROVIDER_TRAINING)))
            .singleElement()
            .satisfies(requirement -> assertThat(requirement.getTextRevision())
                .isEqualTo(AcknowledgementKind.PROVIDER_TRAINING.textRevision()));
    }
}
