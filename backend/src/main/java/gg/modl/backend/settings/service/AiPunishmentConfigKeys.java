package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class AiPunishmentConfigKeys {
    static final String INVALID = "AI_PUNISHMENT_CONFIG_INVALID";

    private static final Pattern CANONICAL_ORDINAL = Pattern.compile("0|[1-9]\\d{0,8}");

    private AiPunishmentConfigKeys() {
    }

    static Optional<Integer> ordinal(@Nullable String id) {
        if (id == null || !CANONICAL_ORDINAL.matcher(id).matches()) {
            return Optional.empty();
        }
        return Optional.of(Integer.parseInt(id));
    }

    static String keyOf(int ordinal) {
        return String.valueOf(ordinal);
    }

    static Map<String, AIPunishmentConfig> keyedByOrdinal(@Nullable Map<String, AIPunishmentConfig> configs) {
        Map<String, AIPunishmentConfig> keyed = new LinkedHashMap<>();
        if (configs == null) {
            return keyed;
        }
        configs.forEach((key, config) -> {
            if (config == null || ordinal(config.getId()).isEmpty() || !config.getId().equals(key)) {
                throw new ValidationException("Each AI punishment type must be keyed by its own punishment type ordinal", INVALID);
            }
            keyed.put(key, config);
        });
        return keyed;
    }
}
