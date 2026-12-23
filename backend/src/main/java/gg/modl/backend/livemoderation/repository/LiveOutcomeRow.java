package gg.modl.backend.livemoderation.repository;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record LiveOutcomeRow(long id, String outcomeTarget, @Nullable String episodeId, boolean agreed, String fingerprint,
                             Instant decidedAt) {
}
