package gg.modl.backend.auth.data;

import java.time.Instant;
import lombok.Value;

@Value
public class WebAuthnCredential {
    String id;
    String email;
    String credentialId;
    byte[] publicKeyCose;
    long signatureCount;
    String userHandle;
    String name;
    Instant createdAt;
    Instant lastUsedAt;
}
