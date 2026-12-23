package gg.modl.backend.screening.settings;

import java.net.URI;
import java.util.List;

public final class ScreeningCatalog {
    public static final URI MODERATION_BASE_URL = URI.create("https://api.openai.com/v1");
    public static final String MODERATION_MODEL = "omni-moderation-latest";
    public static final List<String> MODERATION_CATEGORIES = List.of("harassment", "harassment/threatening", "hate",
        "hate/threatening", "illicit", "illicit/violent", "self-harm", "self-harm/intent", "self-harm/instructions", "sexual",
        "sexual/minors", "violence", "violence/graphic");
    public static final List<String> GUARD_CATEGORIES = List.of("harassment", "hate", "illicit", "self-harm", "sexual",
        "sexual/minors", "violence");

    private ScreeningCatalog() {
    }

    public static List<String> categories(ScreeningKind kind) {
        return switch (kind) {
            case NONE -> List.of();
            case MODERATION_API -> MODERATION_CATEGORIES;
            case GUARD_MODEL -> GUARD_CATEGORIES;
        };
    }
}
