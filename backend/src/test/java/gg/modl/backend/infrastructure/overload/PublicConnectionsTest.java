package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PublicConnectionsTest {
    private static final int MAX_CONNECTIONS = 80;
    private static final int PER_NETWORK = MAX_CONNECTIONS / 8;
    private static final int ALL_PUBLIC = MAX_CONNECTIONS * 5 / 8;

    private final PublicConnections connections = PublicConnections.ofStrangers();
    private final List<SocketChannel> opened = new ArrayList<>();

    @AfterEach
    void closeAll() throws IOException {
        for (SocketChannel channel : opened) {
            channel.close();
        }
    }

    @Test
    void oneNetworkIsCutOffAndOthersAreNot() throws IOException {
        for (int count = 0; count < PER_NETWORK; count++) {
            assertThat(connect("attacker")).isTrue();
        }

        assertThat(connect("attacker")).isFalse();
        assertThat(connect("visitor")).isTrue();
    }

    @Test
    void allStrangersTogetherLeaveRoomForThePlugin() throws IOException {
        for (int count = 0; count < ALL_PUBLIC; count++) {
            assertThat(connect("network-" + count)).isTrue();
        }

        assertThat(connect("one-more")).isFalse();
    }

    @Test
    void everyoneBehindOneProxyLeavesRoomForThePlugin() throws IOException {
        for (int count = 0; count < ALL_PUBLIC; count++) {
            assertThat(connections.admitShared(open(), "172.17.0.1", MAX_CONNECTIONS)).isTrue();
        }

        assertThat(connections.admitShared(open(), "172.17.0.1", MAX_CONNECTIONS)).isFalse();
    }

    @Test
    void closedConnectionsFreeTheirPlaces() throws IOException {
        for (int count = 0; count < PER_NETWORK; count++) {
            connect("attacker");
        }
        opened.getFirst().close();

        assertThat(connect("attacker")).isTrue();
        assertThat(connect("attacker")).isFalse();
    }

    private boolean connect(String network) throws IOException {
        return connections.admit(open(), network, MAX_CONNECTIONS);
    }

    private SocketChannel open() throws IOException {
        SocketChannel channel = SocketChannel.open();
        opened.add(channel);
        return channel;
    }
}
