package gg.modl.backend.support;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

public final class ClosedPort implements AutoCloseable {
    private final Socket boundButNotListening = new Socket();

    public ClosedPort() throws IOException {
        boundButNotListening.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0));
    }

    public int port() {
        return boundButNotListening.getLocalPort();
    }

    @Override
    public void close() throws IOException {
        boundButNotListening.close();
    }
}
