package gg.modl.backend.auth.link;

import java.time.Instant;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@Builder
public class PanelLoginToken {
    String id;
    @ToString.Exclude
    String tokenHash;
    String identityEmail;
    @Nullable String minecraftUuid;
    Instant expiresAt;
    Instant createdAt;
}
