package gg.modl.backend.punishment.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.type.PunishmentType;
import java.math.BigDecimal;
import java.util.Map;
import org.jspecify.annotations.Nullable;

record PunishmentTerms(@Nullable String severity, @Nullable String reason, @Nullable Long duration) {
    private static final int LONG_DIGITS = 19;

    static PunishmentTerms of(CreatePunishmentRequest request, @Nullable PunishmentType type) {
        Map<String, Object> data = request.data() == null ? Map.of() : request.data();
        String dataSeverity = textEntry(data, PunishmentData.SEVERITY);
        String dataReason = textEntry(data, PunishmentData.REASON);
        Long dataDuration = durationEntry(data);
        boolean hasTypedReason = request.reason() != null && !request.reason().isBlank();
        boolean configuredLengthApplies = request.severity() != null && OffenseLevels.escalates(type);
        return new PunishmentTerms(
            request.severity() != null ? request.severity() : dataSeverity,
            hasTypedReason ? request.reason() : dataReason,
            request.duration() != null || configuredLengthApplies ? request.duration() : dataDuration);
    }

    private static @Nullable String textEntry(Map<String, Object> data, String key) {
        Object value = data.get(key);
        if (value == null || value instanceof String) {
            return (String) value;
        }
        throw new ValidationException("data." + key + " must be text", "INVALID_ARGUMENT");
    }

    private static @Nullable Long durationEntry(Map<String, Object> data) {
        Object value = data.get(PunishmentData.DURATION);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            try {
                long millis = wholeNumber(number);
                if (millis >= 0) {
                    return millis;
                }
            } catch (ArithmeticException | NumberFormatException notWhole) {
                throw invalidDuration();
            }
        }
        throw invalidDuration();
    }

    private static long wholeNumber(Number number) {
        BigDecimal value = new BigDecimal(number.toString());
        if (value.precision() - value.scale() > LONG_DIGITS) {
            throw new ArithmeticException("Overflow");
        }
        return value.longValueExact();
    }

    private static ValidationException invalidDuration() {
        return new ValidationException("data." + PunishmentData.DURATION + " must be a whole number of milliseconds, 0 or more",
            "INVALID_ARGUMENT");
    }
}
