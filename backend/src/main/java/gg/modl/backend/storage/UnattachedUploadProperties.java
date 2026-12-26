package gg.modl.backend.storage;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "modl.storage")
public record UnattachedUploadProperties(@DefaultValue("PT24H") Duration unattachedUploadTtl) {
    private static final Duration SHORTEST = Duration.ofHours(1);
    private static final Duration LONGEST = Duration.ofDays(30);

    public UnattachedUploadProperties {
        if (unattachedUploadTtl.compareTo(SHORTEST) < 0 || unattachedUploadTtl.compareTo(LONGEST) > 0) {
            throw new IllegalArgumentException(
                "MODL_STORAGE_UNATTACHED_UPLOAD_TTL must be between 1 hour and 30 days (PT1H to P30D)");
        }
    }
}
