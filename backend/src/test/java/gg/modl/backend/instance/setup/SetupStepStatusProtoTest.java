package gg.modl.backend.instance.setup;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.server.data.SetupStepStatus;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class SetupStepStatusProtoTest {

    @Test
    void onlyDoneReachesTheServiceAsDoneSoItAloneRefusesEveryOtherStatus() {
        Arrays.stream(gg.modl.proto.modl.v1.SetupStepStatus.values())
            .forEach(status -> assertThat(SetupProtoMapper.fromProto(status)).as(status.name())
                .isEqualTo(status == gg.modl.proto.modl.v1.SetupStepStatus.SETUP_STEP_STATUS_DONE
                    ? SetupStepStatus.DONE : SetupStepStatus.PENDING));
    }

    @Test
    void theRetiredSkippedNumberIsReadAsUnrecognized() {
        assertThat(gg.modl.proto.modl.v1.SetupStepStatus.forNumber(3)).isNull();
    }
}
