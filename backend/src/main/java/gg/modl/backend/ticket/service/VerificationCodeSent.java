package gg.modl.backend.ticket.service;

import org.jspecify.annotations.Nullable;

public record VerificationCodeSent(@Nullable String emailHint, int codeLength) {
}
