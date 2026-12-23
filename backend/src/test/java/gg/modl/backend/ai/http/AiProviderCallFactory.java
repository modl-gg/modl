package gg.modl.backend.ai.http;

import gg.modl.backend.ai.protocol.AiProviderCall;

public final class AiProviderCallFactory {
    private AiProviderCallFactory() {
    }

    public static AiProviderCall local(AiConnectScopes scopes) {
        return new AiProviderCall(new AiHttpTransport(new AiAddressPolicy(), scopes));
    }
}
