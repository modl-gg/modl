package gg.modl.backend.instance.reachability;

import gg.modl.backend.infrastructure.util.TextValues;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "modl.game-host")
public record GameHostPort(@Nullable String portHint) {
    public GameHostPort {
        portHint = TextValues.trimmedOrNull(portHint);
    }

    Optional<String> hint() {
        return Optional.ofNullable(portHint);
    }
}
