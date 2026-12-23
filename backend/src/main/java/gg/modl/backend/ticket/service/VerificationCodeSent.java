package gg.modl.backend.ticket.service;

public record VerificationCodeSent(String emailHint, int codeLength) {
}
