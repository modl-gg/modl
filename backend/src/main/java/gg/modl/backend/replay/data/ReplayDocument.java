package gg.modl.backend.replay.data;

import gg.modl.backend.media.MediaStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@NoArgsConstructor
public class ReplayDocument {
    private String id;
    private @Nullable String mcVersion;
    private @Nullable String targetUuid;
    private @Nullable String targetName;
    private long fileSize;
    private @Nullable Integer formatVersion;
    private @Nullable String storageKey;
    private @Nullable String shareStorageKey;
    private MediaStatus status;
    private Instant createdAt;
    private @Nullable List<ReplayLabel> labels;

    public Optional<String> completedStorageKey() {
        return status == MediaStatus.COMPLETE ? Optional.ofNullable(storageKey) : Optional.empty();
    }

    public boolean isViewable() {
        return status == MediaStatus.COMPLETE || status == MediaStatus.PENDING;
    }
}
