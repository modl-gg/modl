package gg.modl.minecraft.core.impl.http;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class ScriptedPanel implements AutoCloseable {
    static final long WAIT_SECONDS = 10;
    private static final String CONTENT_LENGTH = "content-length:";

    private final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    private final BlockingQueue<Answer> script = new LinkedBlockingQueue<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger connections = new AtomicInteger();
    private final Semaphore closed = new Semaphore(0);

    ScriptedPanel() throws IOException {
        startDaemon(this::accept);
    }

    String origin() {
        return "http://127.0.0.1:" + server.getLocalPort();
    }

    ScriptedPanel answers(String answer) {
        script.add(new Answer(answer, false));
        return this;
    }

    ScriptedPanel answersAndCloses(String answer) {
        script.add(new Answer(answer, true));
        return this;
    }

    static String response(int status, int announcedLength, String body) {
        return "HTTP/1.1 " + status + " Scripted\r\nContent-Length: " + announcedLength + "\r\n\r\n" + body;
    }

    static String response(int status, String body) {
        return response(status, body.length(), body);
    }

    List<String> requests() {
        return requests;
    }

    int connections() {
        return connections.get();
    }

    boolean awaitClosedConnection() throws InterruptedException {
        return closed.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void close() throws IOException {
        server.close();
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                connections.incrementAndGet();
                startDaemon(() -> serve(socket));
            } catch (IOException stopped) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (Socket client = socket) {
            InputStream in = new BufferedInputStream(client.getInputStream());
            while (true) {
                requests.add(readRequest(in));
                Answer answer = script.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                if (answer == null) return;
                client.getOutputStream().write(answer.text.getBytes(StandardCharsets.ISO_8859_1));
                if (answer.closes) return;
            }
        } catch (IOException | InterruptedException ended) {
            return;
        } finally {
            closed.release();
        }
    }

    private static String readRequest(InputStream in) throws IOException {
        String requestLine = readLine(in);
        int length = 0;
        for (String header = readLine(in); !header.isEmpty(); header = readLine(in)) {
            if (header.toLowerCase(Locale.ROOT).startsWith(CONTENT_LENGTH)) {
                length = Integer.parseInt(header.substring(CONTENT_LENGTH.length()).trim());
            }
        }
        for (int i = 0; i < length; i++) {
            if (in.read() == -1) throw new EOFException();
        }
        return requestLine;
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int next = in.read(); next != '\n'; next = in.read()) {
            if (next == -1) throw new EOFException();
            if (next != '\r') line.append((char) next);
        }
        return line.toString();
    }

    private static void startDaemon(Runnable work) {
        Thread thread = new Thread(work, "scripted-panel");
        thread.setDaemon(true);
        thread.start();
    }

    private static final class Answer {
        private final String text;
        private final boolean closes;

        private Answer(String text, boolean closes) {
            this.text = text;
            this.closes = closes;
        }
    }
}
