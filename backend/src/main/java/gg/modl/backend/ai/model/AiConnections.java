package gg.modl.backend.ai.model;

import gg.modl.backend.ai.http.AiResolvedScope;
import org.jspecify.annotations.Nullable;
import java.time.Instant;

public interface AiConnections {
    AiConnectionState state();

    void recordShape(AiConnection used, AiRequestShape shape, @Nullable Instant verifiedAt);

    void recordResolvedScope(AiConnection used, AiResolvedScope scope);
}
