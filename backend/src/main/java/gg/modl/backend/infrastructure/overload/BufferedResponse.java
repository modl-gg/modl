package gg.modl.backend.infrastructure.overload;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;

final class BufferedResponse extends HttpServletResponseWrapper {
    private static final String JSON = "json";
    private static final String PROTOBUF = "protobuf";

    private final MemoryLease memory;
    private final boolean answerAlways;
    private final ByteChunks bytes = new ByteChunks();
    private final BufferingStream stream = new BufferingStream();
    private @Nullable PrintWriter writer;
    private boolean direct;
    private boolean overBudget;

    BufferedResponse(HttpServletResponse response, MemoryLease memory, boolean answerAlways) {
        super(response);
        this.memory = memory;
        this.answerAlways = answerAlways;
    }

    boolean isOverBudget() {
        return overBudget;
    }

    long size() {
        return bytes.size();
    }

    void deliver(SlowReaderLimit limit) throws IOException {
        if (writer != null) {
            writer.flush();
        }
        if (direct || bytes.size() == 0 || isCommitted()) {
            return;
        }
        setContentLengthLong(bytes.size());
        limit.write(bytes, getResponse().getOutputStream());
    }

    @Override
    public ServletOutputStream getOutputStream() {
        return stream;
    }

    @Override
    public PrintWriter getWriter() {
        PrintWriter current = writer;
        if (current == null) {
            current = new PrintWriter(new OutputStreamWriter(stream, Charset.forName(getCharacterEncoding())));
            writer = current;
        }
        return current;
    }

    @Override
    public void flushBuffer() throws IOException {
        if (direct) {
            super.flushBuffer();
        }
    }

    @Override
    public void reset() {
        super.reset();
        discard();
    }

    @Override
    public void resetBuffer() {
        super.resetBuffer();
        discard();
    }

    @Override
    public void sendError(int status, String message) throws IOException {
        discard();
        super.sendError(status, message);
    }

    @Override
    public void sendError(int status) throws IOException {
        discard();
        super.sendError(status);
    }

    @Override
    public void sendRedirect(String location) throws IOException {
        discard();
        super.sendRedirect(location);
    }

    private void discard() {
        bytes.clear();
        overBudget = false;
    }

    private boolean holdsBody() {
        String contentType = getContentType();
        return contentType != null && !containsHeader(HttpHeaders.CONTENT_DISPOSITION) && isMessage(contentType.toLowerCase(Locale.ROOT));
    }

    private static boolean isMessage(String contentType) {
        return contentType.contains(JSON) || contentType.contains(PROTOBUF);
    }

    private void keep(byte[] source, int offset, int length) {
        int copied = 0;
        while (copied < length && hasRoom()) {
            copied += bytes.copyFrom(source, offset + copied, length - copied);
        }
    }

    private boolean hasRoom() {
        int room = bytes.missingRoom();
        if (room == 0) {
            return true;
        }
        if (answerAlways) {
            memory.reserveRegardless(room);
        } else if (overBudget || !memory.reserve(room)) {
            bytes.clear();
            overBudget = true;
            return false;
        }
        bytes.addRoom(room);
        return true;
    }

    private final class BufferingStream extends ServletOutputStream {
        @Override
        public void write(int value) throws IOException {
            write(new byte[] {(byte) value}, 0, 1);
        }

        @Override
        public void write(byte[] source, int offset, int length) throws IOException {
            if (!direct && bytes.size() == 0 && !overBudget) {
                direct = !holdsBody();
            }
            if (direct) {
                getResponse().getOutputStream().write(source, offset, length);
            } else {
                keep(source, offset, length);
            }
        }

        @Override
        public void flush() throws IOException {
            if (direct) {
                getResponse().getOutputStream().flush();
            }
        }

        @Override
        public void close() throws IOException {
            if (direct) {
                getResponse().getOutputStream().close();
            }
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            throw new IllegalStateException("A buffered response is written at once");
        }
    }
}
