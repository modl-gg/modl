package gg.modl.backend.media.upload;

import java.time.Instant;
import java.util.Optional;

public interface ClaimedUploads<U extends PendingUpload, V> {
    Optional<U> find(String mediaId);

    boolean claim(MediaUploadClaim claim, Instant now);

    boolean hold(MediaUploadClaim claim);

    boolean complete(MediaUploadClaim claim, UploadedFile file, V validated);

    boolean fail(MediaUploadClaim claim);

    boolean release(MediaUploadClaim claim);
}
