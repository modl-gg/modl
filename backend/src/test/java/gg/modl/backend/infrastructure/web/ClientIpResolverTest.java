package gg.modl.backend.infrastructure.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.instance.InstanceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {
    private static final InstanceProperties UNTRUSTED = new InstanceProperties(null, null, null, null, null, false);
    private static final InstanceProperties TRUSTED = new InstanceProperties(null, null, null, null, null, true);

    @Test
    void usesTheContainerResolvedRemoteAddressAndIgnoresForwardingHeaders() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.10");
        request.addHeader("X-Forwarded-For", "203.0.113.55, 10.0.0.4");
        request.addHeader("CF-Connecting-IP", "203.0.113.56");

        assertEquals("198.51.100.10", new ClientIpResolver().resolve(request));
    }

    @Test
    void anUntrustedForwardedRequestFromAPrivatePeerIsUnidentifiedButStillKeyedByItsPeer() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.17.0.1");
        request.addHeader("X-Forwarded-Proto", "https");

        assertEquals(ClientNetwork.unidentifiedBehind("172.17.0.1"), networks(UNTRUSTED).network(request));
        assertEquals(ClientNetwork.identifiedBy("172.17.0.1"), networks(TRUSTED).network(request));
    }

    @Test
    void aPublicPeerIsItsOwnClientWhateverItForwards() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.10");
        request.addHeader("X-Forwarded-For", "203.0.113.55");

        assertEquals(ClientNetwork.identifiedBy("198.51.100.10"), networks(UNTRUSTED).network(request));
    }

    @Test
    void aDirectRequestIsIdentifiedByItsNetwork() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("2001:db8:1:2::1");

        assertEquals(ClientNetwork.identifiedBy("20010db800010002::/64"), networks(UNTRUSTED).network(request));
    }

    @Test
    void onlyAPublicAddressStandsForOneVisitor() {
        MockHttpServletRequest tunnelled = new MockHttpServletRequest();
        tunnelled.setRemoteAddr("172.17.0.1");
        MockHttpServletRequest direct = new MockHttpServletRequest();
        direct.setRemoteAddr("198.51.101.10");

        assertEquals(ClientNetwork.unidentifiedBehind("172.17.0.1"), networks(UNTRUSTED).publicNetwork(tunnelled));
        assertEquals(ClientNetwork.identifiedBy("198.51.101.10"), networks(UNTRUSTED).publicNetwork(direct));
    }

    @Test
    void theLocalPluginNeverSharesALimitWithAProxyOnItsMachine() {
        MockHttpServletRequest stranger = new MockHttpServletRequest();
        stranger.setRemoteAddr("127.0.0.1");
        MockHttpServletRequest plugin = new MockHttpServletRequest();
        plugin.setRemoteAddr("127.0.0.1");
        plugin.setAttribute(RequestAttribute.LOCAL_PLUGIN, true);

        assertNotEquals(new ClientIpResolver().resolveNetwork(stranger), new ClientIpResolver().resolveNetwork(plugin));
        assertNotEquals(networks(UNTRUSTED).network(stranger), networks(UNTRUSTED).network(plugin));
    }

    private static ClientNetworkResolver networks(InstanceProperties properties) {
        return new ClientNetworkResolver(new ClientIpResolver(), properties);
    }
}
