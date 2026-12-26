package gg.modl.backend.auth.repository;

import gg.modl.backend.auth.data.AuthCode;
import gg.modl.backend.auth.data.AuthCodePurpose;
import java.time.Instant;
import java.util.Optional;

public interface AuthCodeRepository {
    Optional<AuthCode> find(String email, AuthCodePurpose purpose);

    void lock(String email, AuthCodePurpose purpose);

    void delete(String email);

    boolean issue(String email, AuthCodePurpose purpose, String codeHash, Instant issuedAt, Instant codeExpiresAt,
                  Instant previousIssuedBefore);

    Optional<AuthCode> consumeIfHashMatches(String email, AuthCodePurpose purpose, String codeHash, Instant now,
                                            Instant failureWindowStartedAfter, int maxRecentFailures);

    Optional<AuthCode> findIfHashMatches(String email, AuthCodePurpose purpose, String codeHash, Instant now,
                                         Instant failureWindowStartedAfter, int maxRecentFailures);

    void recordFailedAttempt(String email, AuthCodePurpose purpose, Instant now, Instant failureWindowStartedAfter,
                             Instant newWindowRetainedUntil);
}
