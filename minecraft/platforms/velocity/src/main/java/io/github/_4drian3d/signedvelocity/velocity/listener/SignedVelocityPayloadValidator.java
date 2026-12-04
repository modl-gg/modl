package io.github._4drian3d.signedvelocity.velocity.listener;

import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import io.github._4drian3d.signedvelocity.shared.types.QueueType;
import io.github._4drian3d.signedvelocity.shared.types.ResultType;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class SignedVelocityPayloadValidator {
    private static final int MAX_TAIL_VALUES = 2;

    private SignedVelocityPayloadValidator() {
    }

    enum ValidationResult {
        VALID,
        MALFORMED
    }

    static boolean isValid(final byte[] data) {
        return validate(data) == ValidationResult.VALID;
    }

    static ValidationResult validate(final byte[] data) {
        final DataInputStream input = new DataInputStream(new ByteArrayInputStream(data));
        try {
            UUID.fromString(input.readUTF());
            QueueType.getOrThrow(input.readUTF());
            final ResultType resultType = ResultType.getOrThrow(input.readUTF());
            final List<String> tail = new ArrayList<>();
            while (input.available() > 0 && tail.size() <= MAX_TAIL_VALUES) {
                tail.add(input.readUTF());
            }
            return input.available() == 0 && hasValidTail(resultType, tail)
                    ? ValidationResult.VALID
                    : ValidationResult.MALFORMED;
        } catch (final IllegalArgumentException | IOException exception) {
            return ValidationResult.MALFORMED;
        }
    }

    private static boolean hasValidTail(final ResultType resultType, final List<String> tail) {
        return switch (resultType) {
            case ALLOWED -> tail.isEmpty() || endsWithKey(tail, 1);
            case CANCEL -> tail.size() <= 1 || endsWithKey(tail, 2);
            case MODIFY -> tail.size() == 1 || endsWithKey(tail, 2);
        };
    }

    private static boolean endsWithKey(final List<String> tail, final int size) {
        return tail.size() == size && SignedConstants.isVerdictKey(tail.get(size - 1));
    }

    static boolean shouldDisconnectPlayerOriginatedPayload(final byte[] data) {
        return validate(data) == ValidationResult.VALID;
    }
}
