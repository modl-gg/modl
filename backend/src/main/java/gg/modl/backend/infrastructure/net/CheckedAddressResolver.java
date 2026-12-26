package gg.modl.backend.infrastructure.net;

import gg.modl.address.IpLiteral;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import org.apache.hc.client5.http.DnsResolver;

public final class CheckedAddressResolver implements DnsResolver {
    private final HostLookup lookup;
    private final AddressCheck check;

    public CheckedAddressResolver(HostLookup lookup, AddressCheck check) {
        this.lookup = lookup;
        this.check = check;
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        String name = IpLiteral.withoutBrackets(host);
        InetAddress[] addresses = lookup.resolve(name);
        if (addresses.length == 0) {
            throw new UnknownHostException(name);
        }
        for (InetAddress address : addresses) {
            check.require(name, address);
        }
        return addresses.clone();
    }

    @Override
    public List<InetSocketAddress> resolve(String host, int port) throws UnknownHostException {
        return Arrays.stream(resolve(host)).map(address -> new InetSocketAddress(address, port)).toList();
    }

    @Override
    public String resolveCanonicalHostname(String host) {
        return host;
    }

    @FunctionalInterface
    public interface HostLookup {
        HostLookup SYSTEM = InetAddress::getAllByName;

        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    @FunctionalInterface
    public interface AddressCheck {
        void require(String host, InetAddress address) throws UnknownHostException;
    }
}
