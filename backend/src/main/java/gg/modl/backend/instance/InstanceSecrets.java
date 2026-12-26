package gg.modl.backend.instance;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class InstanceSecrets {
    private String authCodeHashSecret;

    private String storageSigningKey;

    private String setupCodeHash;

    private Instant setupCodeExpiresAt;

    private Integer setupCodeFailedAttempts;
}
