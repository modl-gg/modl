package gg.modl.backend.infrastructure.overload;

import java.nio.channels.SocketChannel;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class PublicConnections {
    private static final int EIGHTHS = 8;

    private final int allEighths;
    private final int networkEighths;
    private final Map<SocketChannel, String> open = new HashMap<>();
    private final Map<String, Integer> countByNetwork = new HashMap<>();

    static PublicConnections ofStrangers() {
        return new PublicConnections(5, 1);
    }

    static PublicConnections ofPlugins() {
        return new PublicConnections(2, 1);
    }

    boolean admit(SocketChannel connection, String network, int maxConnections) {
        return admit(connection, network, maxConnections * allEighths / EIGHTHS, maxConnections * networkEighths / EIGHTHS);
    }

    boolean admitShared(SocketChannel connection, String proxy, int maxConnections) {
        int most = maxConnections * allEighths / EIGHTHS;
        return admit(connection, proxy, most, most);
    }

    private boolean admit(SocketChannel connection, String network, int most, int mostPerNetwork) {
        if (isFull(network, most, mostPerNetwork)) {
            forgetClosed();
            if (isFull(network, most, mostPerNetwork)) {
                return false;
            }
        }
        open.put(connection, network);
        countByNetwork.merge(network, 1, Integer::sum);
        return true;
    }

    private boolean isFull(String network, int most, int mostPerNetwork) {
        return open.size() >= most || countByNetwork.getOrDefault(network, 0) >= mostPerNetwork;
    }

    private void forgetClosed() {
        Iterator<Map.Entry<SocketChannel, String>> connections = open.entrySet().iterator();
        while (connections.hasNext()) {
            Map.Entry<SocketChannel, String> connection = connections.next();
            if (!connection.getKey().isOpen()) {
                countByNetwork.computeIfPresent(connection.getValue(), (network, count) -> count == 1 ? null : count - 1);
                connections.remove();
            }
        }
    }
}
