package gg.modl.backend.email;

import gg.modl.address.IpLiteral;
import gg.modl.backend.infrastructure.net.HostNames;
import org.jspecify.annotations.Nullable;

final class MailRules {
    private static final int MIN_PORT = 1;
    private static final int MAX_PORT = 65_535;

    private MailRules() {
    }

    static boolean isPort(int port) {
        return port >= MIN_PORT && port <= MAX_PORT;
    }

    static boolean isHost(String host) {
        return HostNames.isHost(host);
    }

    static boolean isSender(@Nullable String address) {
        return EmailAddressUtil.isValid(address);
    }

    static String withoutIpv6Brackets(String host) {
        if (!host.startsWith("[") || !host.endsWith("]")) {
            return host;
        }
        String address = host.substring(1, host.length() - 1);
        return IpLiteral.isIpv6Literal(address) ? address : host;
    }
}
