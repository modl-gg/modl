package gg.modl.backend.storage.repository;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface AttachedFileRepository {
    List<AttachedFile> findStoredBetween(Instant since, Instant before, @Nullable AttachedFile after, int limit);

    List<String> lockForDeletion(List<String> keys);

    Set<String> findNeededSince(List<String> keys, Instant cutoff, Instant now);

    Set<String> findKeptForever();

    void lockMentioned(String text);
}
