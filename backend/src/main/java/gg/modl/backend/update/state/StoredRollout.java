package gg.modl.backend.update.state;

import java.time.Instant;

public record StoredRollout(String version, String envelope, Instant startedAt, boolean restarting, boolean continued) {
}
