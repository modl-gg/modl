package gg.modl.backend.ai.http;

import gg.modl.address.AddressScope;
import java.net.InetAddress;

public enum AiResolvedScope {
    LOCAL,
    PUBLIC;

    public static AiResolvedScope of(InetAddress address) {
        return AddressScope.classify(address) == AddressScope.PUBLIC ? PUBLIC : LOCAL;
    }
}
