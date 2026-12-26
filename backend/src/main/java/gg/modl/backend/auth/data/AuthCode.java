package gg.modl.backend.auth.data;

import java.time.Instant;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@Builder
public class AuthCode {
    String email;
    AuthCodePurpose purpose;
    @ToString.Exclude
    @Nullable String codeHash;
    int failedAttempts;
    @Nullable Instant issuedAt;
    @Nullable Instant codeExpiresAt;
    int recentFailures;
    @Nullable Instant failureWindowStartedAt;
    Instant expiresAt;
}
