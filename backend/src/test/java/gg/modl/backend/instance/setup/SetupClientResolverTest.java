package gg.modl.backend.instance.setup;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import gg.modl.backend.instance.InstanceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class SetupClientResolverTest {
    private static final InstanceProperties UNTRUSTED = new InstanceProperties(null, null, null, null, null, false);
    private static final InstanceProperties TRUSTED = new InstanceProperties(null, null, null, null, null, true);

    @Test
    void aDirectClientIsIdentifiedByItsAddress() {
        assertThat(resolver(UNTRUSTED).resolve(request("203.0.113.7"))).isEqualTo(SetupClient.identifiedBy("203.0.113.7"));
    }

    @Test
    void anUntrustedForwardedRequestFromAPrivatePeerIsUnidentified() {
        MockHttpServletRequest request = request("127.0.0.1");
        request.addHeader("X-Forwarded-For", "203.0.113.7");

        assertThat(resolver(UNTRUSTED).resolve(request)).isEqualTo(SetupClient.unidentified());
    }

    @Test
    void aPublicPeerWithAnUntrustedForwardedHeaderIsIdentifiedByItsOwnAddress() {
        MockHttpServletRequest request = request("203.0.113.7");
        request.addHeader("X-Forwarded-For", "198.51.100.9");

        assertThat(resolver(UNTRUSTED).resolve(request)).isEqualTo(SetupClient.identifiedBy("203.0.113.7"));
    }

    @Test
    void aTrustedForwardedRequestIsIdentifiedByTheResolvedAddress() {
        MockHttpServletRequest request = request("203.0.113.7");
        request.addHeader("X-Forwarded-For", "203.0.113.7");

        assertThat(resolver(TRUSTED).resolve(request)).isEqualTo(SetupClient.identifiedBy("203.0.113.7"));
    }

    @Test
    void ipv6ClientsCountPerSlash64Network() {
        SetupClientResolver resolver = resolver(UNTRUSTED);

        assertThat(resolver.resolve(request("2001:db8:1:2::1")))
            .isEqualTo(resolver.resolve(request("2001:db8:1:2:ffff:ffff:ffff:ffff")))
            .isNotEqualTo(resolver.resolve(request("2001:db8:1:3::1")));
    }

    private static SetupClientResolver resolver(InstanceProperties properties) {
        return new SetupClientResolver(new ClientNetworkResolver(new ClientIpResolver(), properties));
    }

    private static MockHttpServletRequest request(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/public/setup/claim");
        request.setRemoteAddr(remoteAddress);
        return request;
    }
}
