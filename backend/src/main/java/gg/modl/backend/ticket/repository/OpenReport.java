package gg.modl.backend.ticket.repository;

import java.time.Instant;

public record OpenReport(Instant createdAt, String id) implements Comparable<OpenReport> {
    public static OpenReport startingAt(Instant createdAt) {
        return new OpenReport(createdAt, "");
    }

    @Override
    public int compareTo(OpenReport other) {
        int byTime = createdAt.compareTo(other.createdAt);
        return byTime != 0 ? byTime : id.compareTo(other.id);
    }
}
