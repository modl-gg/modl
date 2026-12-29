package gg.modl.backend.ticket.access;

import org.jspecify.annotations.Nullable;

public record VerificationCodeSent(@Nullable String emailHint, int codeLength) {
}
