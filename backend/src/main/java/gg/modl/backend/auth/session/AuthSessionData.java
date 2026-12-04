package gg.modl.backend.auth.session;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@Builder
@AllArgsConstructor
public class AuthSessionData {
    @ToString.Exclude
    private String id;

    private String email;

    private Instant createdAt;

    private Instant expiresAt;

    private @Nullable String ipAddress;

    private @Nullable String userAgent;

    @ToString.Exclude
    private String sessionKeyHash;

    private AuthMethod authMethod;

    private boolean secondFactorVerified;

    public String publicId() {
        return SessionPublicId.of(id);
    }
}
