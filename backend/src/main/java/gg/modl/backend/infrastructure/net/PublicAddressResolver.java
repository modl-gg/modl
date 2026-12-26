package gg.modl.backend.infrastructure.net;

import gg.modl.address.AddressScope;
import gg.modl.backend.infrastructure.net.CheckedAddressResolver.HostLookup;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.apache.hc.client5.http.DnsResolver;

public final class PublicAddressResolver implements DnsResolver {
    private final CheckedAddressResolver resolver;

    public PublicAddressResolver(HostLookup lookup) {
        this.resolver = new CheckedAddressResolver(lookup, PublicAddressResolver::requirePublic);
    }

    public static PublicAddressResolver usingSystemDns() {
        return new PublicAddressResolver(HostLookup.SYSTEM);
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        return resolver.resolve(host);
    }

    @Override
    public List<InetSocketAddress> resolve(String host, int port) throws UnknownHostException {
        return resolver.resolve(host, port);
    }

    @Override
    public String resolveCanonicalHostname(String host) {
        return resolver.resolveCanonicalHostname(host);
    }

    private static void requirePublic(String host, InetAddress address) throws NonPublicAddressException {
        if (!AddressScope.classify(address).isPublic()) {
            throw new NonPublicAddressException(host);
        }
    }

    public static final class NonPublicAddressException extends UnknownHostException {
        public NonPublicAddressException(String host) {
            super(host + " resolved to a non-public address");
        }
    }
}
