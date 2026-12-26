package gg.modl.backend.infrastructure.net;

import gg.modl.address.IpLiteral;
import java.util.regex.Pattern;

public final class HostNames {
    private static final Pattern HOST_NAME = Pattern.compile("[A-Za-z0-9._-]{1,253}");

    private HostNames() {
    }

    public static boolean isHost(String value) {
        return HOST_NAME.matcher(value).matches() || IpLiteral.isIpv6Literal(value);
    }
}
