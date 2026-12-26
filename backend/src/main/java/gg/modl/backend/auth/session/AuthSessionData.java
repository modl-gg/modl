package gg.modl.backend.auth.session;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;

@Value
@Builder
@AllArgsConstructor
public class AuthSessionData {
    @ToString.Exclude
    private String id;

    private String email;

    private Instant createdAt;

    private Instant expiresAt;

    private AuthMethod authMethod;

    private boolean secondFactorVerified;

    public String publicId() {
        return SessionPublicId.of(id);
    }
}
