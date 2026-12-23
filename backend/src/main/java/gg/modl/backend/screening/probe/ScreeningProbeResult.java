package gg.modl.backend.screening.probe;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Duration;
import org.jspecify.annotations.Nullable;

public record ScreeningProbeResult(boolean success, @Nullable AiFailureKind failure, Duration latency, @Nullable Integer upstreamStatus,
                                   @Nullable AiResolvedScope resolvedScope) {
}
