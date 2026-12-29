package gg.modl.backend.ticket.access;

import java.time.Instant;

public record VerificationFailures(int count, Instant windowEndsAt) {
}
