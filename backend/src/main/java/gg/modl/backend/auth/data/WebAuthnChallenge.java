package gg.modl.backend.auth.data;

import java.time.Instant;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class WebAuthnChallenge {
    String id;
    String challengeJson;
    @Nullable String email;
    Instant expiresAt;
}
