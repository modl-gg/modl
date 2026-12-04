package com.alessiodp.libby.download;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

final class TruncatingServer implements AutoCloseable {
    private static final int BACKLOG = 50;
    private static final byte[] END_OF_HEAD = {'\r', '\n', '\r', '\n'};

    private final ServerSocket socket;
    private final byte[] content;
    private final int truncatedResponses;
    private final int truncatedLength;
    private final AtomicInteger requests = new AtomicInteger();
    private final Thread acceptor;

    private TruncatingServer(ServerSocket socket, byte[] content, int truncatedResponses, int truncatedLength) {
        this.socket = socket;
        this.content = content;
        this.truncatedResponses = truncatedResponses;
        this.truncatedLength = truncatedLength;
        this.acceptor = new Thread(this::serve, "truncating-artifact-server");
        this.acceptor.setDaemon(true);
    }

    static TruncatingServer start(byte[] content, int truncatedResponses, int truncatedLength) throws IOException {
        TruncatingServer server = new TruncatingServer(new ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress()),
                content, truncatedResponses, truncatedLength);
        server.acceptor.start();
        return server;
    }

    int requests() {
        return requests.get();
    }

    String url(String path) {
        return "http://" + socket.getInetAddress().getHostAddress() + ":" + socket.getLocalPort() + path;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    private void serve() {
        while (true) {
            Socket client;
            try {
                client = socket.accept();
            } catch (IOException closed) {
                return;
            }
            respond(client);
        }
    }

    private void respond(Socket client) {
        try (Socket connection = client) {
            readRequestHead(connection.getInputStream());
            int attempt = requests.incrementAndGet();
            int length = attempt <= truncatedResponses ? truncatedLength : content.length;
            OutputStream output = connection.getOutputStream();
            output.write(("HTTP/1.1 200 OK\r\nContent-Length: " + content.length + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            output.write(content, 0, length);
            output.flush();
        } catch (IOException ignored) {
        }
    }

    private static void readRequestHead(InputStream input) throws IOException {
        int matched = 0;
        while (matched < END_OF_HEAD.length) {
            int next = input.read();
            if (next == -1) throw new IOException("the request ended before its head");
            matched = next == END_OF_HEAD[matched] ? matched + 1 : (next == END_OF_HEAD[0] ? 1 : 0);
        }
    }
}
