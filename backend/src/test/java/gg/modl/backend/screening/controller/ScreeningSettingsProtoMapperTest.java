package gg.modl.backend.screening.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.screening.settings.ScreeningConnectionInput;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.proto.modl.v1.SaveScreeningConnectionRequest;
import org.junit.jupiter.api.Test;

class ScreeningSettingsProtoMapperTest {
    @Test
    void anUnspecifiedKindIsAnInvalidArgument() {
        SaveScreeningConnectionRequest request = SaveScreeningConnectionRequest.newBuilder()
            .setKind(gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_UNSPECIFIED)
            .build();

        assertThatThrownBy(() -> ScreeningSettingsProtoMapper.toInput(request))
            .isInstanceOf(ValidationException.class)
            .hasFieldOrPropertyWithValue("machineCode", "INVALID_ARGUMENT");
    }

    @Test
    void theAiModelKeepsItsChosenModel() {
        SaveScreeningConnectionRequest request = SaveScreeningConnectionRequest.newBuilder()
            .setKind(gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_AI_MODEL)
            .setAiModel("cheap-model")
            .build();

        assertThat(ScreeningSettingsProtoMapper.toInput(request))
            .isEqualTo(new ScreeningConnectionInput(ScreeningKind.AI_MODEL, null, null, null, null, "cheap-model"));
    }

    @Test
    void noneTurnsScreeningOff() {
        SaveScreeningConnectionRequest request = SaveScreeningConnectionRequest.newBuilder()
            .setKind(gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_NONE)
            .build();

        assertThat(ScreeningSettingsProtoMapper.toInput(request).kind()).isEqualTo(ScreeningKind.NONE);
    }
}
