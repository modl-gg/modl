package gg.modl.minecraft.api;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

@NoArgsConstructor @AllArgsConstructor @Getter
public final class Evidence {
    private static final String DEFAULT_DISPLAY_TEXT = "Evidence";

    private @Nullable String text;
    private @Nullable String url;
    private String type;
    private @Nullable String uploadedBy;
    private @Nullable Instant uploadedAt;
    private @Nullable String fileName;
    private @Nullable String fileType;
    private @Nullable Long fileSize;

    public String getDisplayText() {
        if (url != null && !url.isEmpty()) return url;
        if (text != null && !text.isEmpty()) return text;
        if (fileName != null && !fileName.isEmpty()) return fileName;
        return DEFAULT_DISPLAY_TEXT;
    }
}
