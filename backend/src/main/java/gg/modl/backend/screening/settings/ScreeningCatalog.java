package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityCatalog;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ScreeningCatalog implements CapabilityCatalog<ScreeningProvider> {
    public static final URI MODERATION_BASE_URL = URI.create("https://api.openai.com/v1");
    public static final String MODERATION_MODEL = "omni-moderation-latest";
    public static final List<String> MODERATION_CATEGORIES = List.of("harassment", "harassment/threatening", "hate",
        "hate/threatening", "illicit", "illicit/violent", "self-harm", "self-harm/intent", "self-harm/instructions", "sexual",
        "sexual/minors", "violence", "violence/graphic");
    public static final List<String> GUARD_CATEGORIES = List.of("harassment", "hate", "illicit", "self-harm", "sexual",
        "sexual/minors", "violence");
    public static final ScreeningProvider MODERATION_API =
        new ScreeningProvider(ScreeningKind.MODERATION_API, "OpenAI moderation", MODERATION_BASE_URL, true, MODERATION_MODEL);
    public static final ScreeningProvider GUARD_MODEL = new ScreeningProvider(ScreeningKind.GUARD_MODEL, "Guard model", null, false, null);
    public static final ScreeningProvider AI_MODEL = new ScreeningProvider(ScreeningKind.AI_MODEL, "AI moderation", null, false, null);
    private static final Pattern MODEL_ID = Pattern.compile("[\\x21-\\x7E]{1,200}");
    private static final List<ScreeningProvider> PROVIDERS = List.of(MODERATION_API, GUARD_MODEL, AI_MODEL);

    public static List<String> categories(ScreeningKind kind) {
        return switch (kind) {
            case NONE -> List.of();
            case MODERATION_API -> MODERATION_CATEGORIES;
            case GUARD_MODEL, AI_MODEL -> GUARD_CATEGORIES;
        };
    }

    public static Optional<ScreeningProvider> of(ScreeningKind kind) {
        return PROVIDERS.stream().filter(provider -> provider.kind() == kind).findFirst();
    }

    @Override
    public List<ScreeningProvider> all() {
        return PROVIDERS;
    }

    @Override
    public Optional<ScreeningProvider> find(@Nullable String id) {
        if (id == null) {
            return Optional.empty();
        }
        String normalized = id.strip().toLowerCase(Locale.ROOT).replace('_', '-');
        return PROVIDERS.stream().filter(provider -> provider.id().equals(normalized)).findFirst();
    }

    @Override
    public boolean acceptsModel(ScreeningProvider provider, String model) {
        return MODEL_ID.matcher(model).matches();
    }
}
