package gg.modl.backend.auth.signin;

import gg.modl.backend.auth.settings.SignInMethod;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record AccountSecurity(
    SignInMethod method,
    boolean hasPassword,
    boolean totpEnabled,
    @Nullable Instant totpEnabledAt,
    int recoveryCodesRemaining,
    int passkeyCount,
    boolean secondFactorRequired,
    SecondFactorState state,
    EmailChangeProof emailChangeProof
) {
}
