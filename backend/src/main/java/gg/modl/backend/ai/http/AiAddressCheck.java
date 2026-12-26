package gg.modl.backend.ai.http;

import gg.modl.backend.infrastructure.net.CheckedAddressResolver.AddressCheck;
import java.net.InetAddress;

final class AiAddressCheck implements AddressCheck {
    private final AiAddressPolicy policy;
    private final boolean plainHttp;

    AiAddressCheck(AiAddressPolicy policy, boolean plainHttp) {
        this.policy = policy;
        this.plainHttp = plainHttp;
    }

    @Override
    public void require(String host, InetAddress address) throws AiBlockedAddressException {
        if (policy.check(address, plainHttp) != AiAddressPolicy.Verdict.ALLOWED) {
            throw new AiBlockedAddressException(host);
        }
    }
}
