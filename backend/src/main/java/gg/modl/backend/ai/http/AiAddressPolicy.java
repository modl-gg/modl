package gg.modl.backend.ai.http;

import gg.modl.address.AddressScope;
import gg.modl.address.IpLiteral;
import java.net.InetAddress;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
public class AiAddressPolicy {
    private static final Set<InetAddress> CLOUD_METADATA_HOSTS = Stream.of(
            "100.100.100.200", "168.63.129.16", "192.0.0.192", "fd00:ec2::254", "fd20:ce::254")
        .map(AiAddressPolicy::literal)
        .collect(Collectors.toUnmodifiableSet());

    public Verdict check(InetAddress address, boolean plainHttp) {
        if (CLOUD_METADATA_HOSTS.contains(AddressScope.effectiveAddress(address))) {
            return Verdict.BLOCKED;
        }
        return switch (AddressScope.classify(address)) {
            case UNSPECIFIED, LINK_LOCAL, RESERVED -> Verdict.BLOCKED;
            case LOOPBACK, PRIVATE, CARRIER_GRADE_NAT, UNIQUE_LOCAL -> Verdict.ALLOWED;
            case PUBLIC -> plainHttp ? Verdict.PLAIN_HTTP_PUBLIC : Verdict.ALLOWED;
        };
    }

    private static InetAddress literal(String value) {
        InetAddress address = IpLiteral.parseOrNull(value);
        if (address == null) {
            throw new IllegalArgumentException("Invalid address literal " + value);
        }
        return address;
    }

    public enum Verdict {
        ALLOWED,
        BLOCKED,
        PLAIN_HTTP_PUBLIC
    }
}
