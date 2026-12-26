package gg.modl.backend.auth.link;

import java.time.Instant;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;

@Value
@Builder
public class MinecraftLinkCode {
    String id;
    @ToString.Exclude
    String codeHash;
    String identityEmail;
    Instant expiresAt;
    Instant createdAt;
}
