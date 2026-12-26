package gg.modl.backend.infrastructure.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.net.CheckedAddressResolver.AddressCheck;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CheckedAddressResolverTest {
    private static final AddressCheck NO_LOOPBACK = (host, address) -> {
        if (address.isLoopbackAddress()) {
            throw new UnknownHostException(host + " is refused");
        }
    };

    @Test
    void oneRefusedAddressRefusesTheWholeAnswer() throws UnknownHostException {
        InetAddress good = InetAddress.getByName("192.0.2.10");
        InetAddress bad = InetAddress.getByName("127.0.0.1");
        CheckedAddressResolver mixed = new CheckedAddressResolver(host -> new InetAddress[] {good, bad, good}, NO_LOOPBACK);

        assertThatThrownBy(() -> mixed.resolve("example.com", 443)).isInstanceOf(UnknownHostException.class)
            .hasMessage("example.com is refused");
    }

    @Test
    void everyAcceptedAddressKeepsItsOrderAndGetsThePort() throws UnknownHostException {
        InetAddress first = InetAddress.getByName("192.0.2.10");
        InetAddress second = InetAddress.getByName("192.0.2.11");
        CheckedAddressResolver resolver = new CheckedAddressResolver(host -> new InetAddress[] {first, second}, NO_LOOPBACK);

        assertThat(resolver.resolve("example.com", 443))
            .containsExactly(new InetSocketAddress(first, 443), new InetSocketAddress(second, 443));
    }

    @Test
    void anAddressInBracketsIsLookedUpWithoutThem() throws UnknownHostException {
        List<String> lookedUp = new ArrayList<>();
        InetAddress address = InetAddress.getByName("2001:db8::1");
        CheckedAddressResolver resolver = new CheckedAddressResolver(host -> {
            lookedUp.add(host);
            return new InetAddress[] {address};
        }, NO_LOOPBACK);

        assertThat(resolver.resolve("[2001:db8::1]")).containsExactly(address);
        assertThat(lookedUp).containsExactly("2001:db8::1");
    }

    @Test
    void anEmptyAnswerIsAnUnknownHost() {
        CheckedAddressResolver empty = new CheckedAddressResolver(host -> new InetAddress[0], NO_LOOPBACK);

        assertThatThrownBy(() -> empty.resolve("example.com")).isInstanceOf(UnknownHostException.class);
    }
}
