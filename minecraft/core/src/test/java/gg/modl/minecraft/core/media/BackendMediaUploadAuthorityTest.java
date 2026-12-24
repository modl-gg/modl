package gg.modl.minecraft.core.media;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BackendMediaUploadAuthorityTest {
    @Test
    void theAdvisedDelayIsUsedWithinItsBounds() {
        assertEquals(5_000L, BackendMediaUploadAuthority.retryAfterMs("5"));
        assertEquals(1_000L, BackendMediaUploadAuthority.retryAfterMs("0"));
        assertEquals(30_000L, BackendMediaUploadAuthority.retryAfterMs("3600"));
    }

    @Test
    void aMissingOrUnreadableDelayWaitsTheDefault() {
        assertEquals(5_000L, BackendMediaUploadAuthority.retryAfterMs(null));
        assertEquals(5_000L, BackendMediaUploadAuthority.retryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT"));
    }
}
