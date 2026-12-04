package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThat;

import build.buf.protovalidate.ValidationResult;
import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.buf.validate.Int32Rules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.infrastructure.proto.ProtoFieldViolation;
import gg.modl.backend.infrastructure.proto.ProtoValidationException;
import gg.modl.proto.modl.v1.AiLimits;
import gg.modl.proto.modl.v1.AiLimitsUpdate;
import gg.modl.proto.modl.v1.UpdateAiSettingsRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiLimitsRulesTest {
    private static final String LIMITS_PATH = "limits_update.limits.";

    private final Validator validator = ValidatorFactory.newBuilder().build();

    @Test
    void everyUsageLimitHasOneBoundedRequestField() {
        List<FieldDescriptor> fields = AiLimits.getDescriptor().getFields();

        assertThat(fields).hasSameSizeAs(AiUsageLimits.class.getRecordComponents());
        fields.forEach(field -> {
            Int32Rules rules = rulesOf(field);
            assertThat(rules.hasGte()).as(field.getName()).isTrue();
            assertThat(rules.hasLte()).as(field.getName()).isTrue();
        });
    }

    @Test
    void theRequestRulesAndTheStoredLimitsAcceptTheSameValues() throws ValidationException {
        for (FieldDescriptor field : AiLimits.getDescriptor().getFields()) {
            Int32Rules rules = rulesOf(field);
            for (int value : new int[] {rules.getGte() - 1, rules.getGte(), rules.getLte(), rules.getLte() + 1}) {
                boolean inRange = value >= rules.getGte() && value <= rules.getLte();
                UpdateAiSettingsRequest request = requestWith(field, value);

                assertThat(validator.validate(request).isSuccess()).as(field.getName() + "=" + value).isEqualTo(inRange);
                assertThat(AiSettingsProtoMapper.toLimitsUpdate(request.getLimitsUpdate()).limits().withinBounds())
                    .as(field.getName() + "=" + value).isEqualTo(inRange);
            }
        }
    }

    @Test
    void anOutOfRangeLimitIsRefusedAtTheRequestWithItsFieldNamed() throws ValidationException {
        for (FieldDescriptor field : AiLimits.getDescriptor().getFields()) {
            ValidationResult result = validator.validate(requestWith(field, rulesOf(field).getLte() + 1));

            assertThat(new ProtoValidationException(result).getViolations())
                .extracting(ProtoFieldViolation::fieldPath)
                .containsExactly(LIMITS_PATH + field.getName());
        }
    }

    private static UpdateAiSettingsRequest requestWith(FieldDescriptor field, int value) {
        AiLimits limits = defaultLimits().toBuilder().setField(field, value).build();
        return UpdateAiSettingsRequest.newBuilder()
            .setLimitsUpdate(AiLimitsUpdate.newBuilder().setExpectedVersion(0).setLimits(limits))
            .build();
    }

    private static AiLimits defaultLimits() {
        AiUsageLimits defaults = AiUsageLimits.DEFAULTS;
        return AiLimits.newBuilder()
            .setCallsPerHour(defaults.callsPerHour())
            .setCallsPerDay(defaults.callsPerDay())
            .setReportsPerReporterPerHour(defaults.reportsPerReporterPerHour())
            .setConcurrentCalls(defaults.concurrentCalls())
            .setMaxOutputTokens(defaults.maxOutputTokens())
            .build();
    }

    private static Int32Rules rulesOf(FieldDescriptor field) {
        return field.getOptions().getExtension(ValidateProto.field).getInt32();
    }
}
