package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.PunishmentType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiPunishmentEligibility {
    public static final String INELIGIBLE = "AI_PUNISHMENT_TYPE_INELIGIBLE";

    private final PunishmentTypeService punishmentTypeService;

    public void requireEligible(Server server, @Nullable Map<String, AIPunishmentConfig> stored,
                                @Nullable Map<String, AIPunishmentConfig> requested) {
        Set<String> alreadyEnabled = enabled(stored).stream().map(AIPunishmentConfig::getId).collect(Collectors.toSet());
        List<String> refused = enabled(requested).stream()
            .filter(config -> !alreadyEnabled.contains(config.getId()))
            .filter(config -> !eligible(server, config))
            .map(config -> named(server, config))
            .map(config -> config.getName() != null ? config.getName() : config.getId())
            .toList();
        if (!refused.isEmpty()) {
            throw new ValidationException("These punishment types cannot take AI suggestions because they are manual, "
                + "identity-restricted, or lack a length for every severity and offense level: " + String.join(", ", refused),
                INELIGIBLE);
        }
    }

    public List<AIPunishmentConfig> offered(Server server, AIModerationSettings settings) {
        return enabled(settings.getAiPunishmentConfigs()).stream()
            .filter(config -> eligible(server, config))
            .map(config -> named(server, config))
            .toList();
    }

    public Map<String, AIPunishmentConfig> named(Server server, @Nullable Map<String, AIPunishmentConfig> configs) {
        Map<String, AIPunishmentConfig> named = new LinkedHashMap<>();
        if (configs != null) {
            configs.forEach((key, config) -> {
                if (config != null) {
                    named.put(key, named(server, config));
                }
            });
        }
        return named;
    }

    public boolean accepts(Server server, AIModerationSettings settings, int typeOrdinal, String severity) {
        Map<String, AIPunishmentConfig> configs = settings.getAiPunishmentConfigs();
        AIPunishmentConfig config = configs == null ? null : configs.get(AiPunishmentConfigKeys.keyOf(typeOrdinal));
        return config != null && config.isEnabled() && punishmentTypeService.getPunishmentTypeByOrdinal(server, typeOrdinal)
            .filter(type -> type.acceptsAiSuggestion(severity))
            .isPresent();
    }

    private boolean eligible(Server server, AIPunishmentConfig config) {
        return typeOf(server, config).filter(PunishmentType::acceptsAiSuggestions).isPresent();
    }

    private AIPunishmentConfig named(Server server, AIPunishmentConfig config) {
        return typeOf(server, config)
            .map(PunishmentType::getName)
            .map(name -> config.toBuilder().name(name).build())
            .orElse(config);
    }

    private Optional<PunishmentType> typeOf(Server server, AIPunishmentConfig config) {
        return AiPunishmentConfigKeys.ordinal(config.getId())
            .flatMap(ordinal -> punishmentTypeService.getPunishmentTypeByOrdinal(server, ordinal));
    }

    private static List<AIPunishmentConfig> enabled(@Nullable Map<String, AIPunishmentConfig> configs) {
        return configs == null ? List.of() : configs.values().stream()
            .filter(Objects::nonNull)
            .filter(AIPunishmentConfig::isEnabled)
            .toList();
    }
}
