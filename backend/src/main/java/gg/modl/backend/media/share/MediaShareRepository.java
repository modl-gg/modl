package gg.modl.backend.media.share;

import gg.modl.backend.media.MediaKind;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface MediaShareRepository {
    boolean insertWithinLimit(MediaShare share, int openLimit, int closedKept, Instant now);

    List<MediaShare> listFor(MediaKind kind, String mediaId);

    Optional<MediaShare> findFor(MediaKind kind, String mediaId, String shareId);

    Optional<MediaShare> findByTokenHash(String tokenHash);

    boolean revoke(String shareId, Instant revokedAt);

    void addViews(String shareId, long views, Instant lastViewedAt);

    Set<String> findMediaIdsWithOpenShare(MediaKind kind, Collection<String> mediaIds, Instant now);

    long deleteFor(MediaKind kind, Collection<String> mediaIds);
}
