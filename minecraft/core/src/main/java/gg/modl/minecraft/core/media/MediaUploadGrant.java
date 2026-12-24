package gg.modl.minecraft.core.media;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Value
public class MediaUploadGrant {
    private static final String DEFAULT_METHOD = "PUT";

    String mediaId;
    String uploadUrl;
    String method;
    Map<String, String> requiredHeaders;

    public MediaUploadGrant(String mediaId, String uploadUrl, @Nullable String method,
                            @Nullable Map<String, String> requiredHeaders) {
        this.mediaId = mediaId;
        this.uploadUrl = uploadUrl;
        this.method = method == null || method.trim().isEmpty() ? DEFAULT_METHOD : method.trim().toUpperCase(Locale.ROOT);
        this.requiredHeaders = Collections.unmodifiableMap(new LinkedHashMap<>(
                requiredHeaders == null ? Collections.<String, String>emptyMap() : requiredHeaders));
    }
}
