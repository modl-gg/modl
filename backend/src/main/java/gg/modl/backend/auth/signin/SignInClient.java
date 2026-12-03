package gg.modl.backend.auth.signin;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import org.jspecify.annotations.Nullable;

public record SignInClient(@Nullable String ipAddress, @Nullable String userAgent, ClientNetwork network) {
    public static SignInClient unidentified() {
        return new SignInClient(null, null, ClientNetwork.unknown());
    }
}
