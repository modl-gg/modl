package gg.modl.backend.ai.http;

import java.net.InetAddress;
import java.net.UnknownHostException;

public final class AiScopeResolvers {
    private AiScopeResolvers() {
    }

    public static AiScopeResolver offline(AiConnectScopes scopes) {
        return new AiScopeResolver(scopes, host -> {
            throw new UnknownHostException(host);
        });
    }

    public static AiScopeResolver resolving(AiConnectScopes scopes, InetAddress address) {
        return new AiScopeResolver(scopes, host -> new InetAddress[] {address});
    }
}
