package gg.modl.backend.player.repository;

import gg.modl.backend.retention.CursorBatch;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record IpPruneBatch(long deleted, @Nullable IpHistoryKey resumeAfter) implements CursorBatch<IpHistoryKey> {
    @Override
    public Optional<IpHistoryKey> next() {
        return Optional.ofNullable(resumeAfter);
    }
}
