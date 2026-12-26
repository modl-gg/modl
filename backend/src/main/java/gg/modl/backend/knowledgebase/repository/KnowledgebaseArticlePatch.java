package gg.modl.backend.knowledgebase.repository;

import java.time.Instant;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder
public record KnowledgebaseArticlePatch(
    @Nullable String title,
    @Nullable String content,
    @Nullable Boolean visible,
    Instant updatedAt
) {
    public boolean changesText() {
        return title != null || content != null;
    }

    public boolean isEmpty() {
        return !changesText() && visible == null;
    }
}
