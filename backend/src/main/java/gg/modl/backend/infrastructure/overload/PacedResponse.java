package gg.modl.backend.infrastructure.overload;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import lombok.RequiredArgsConstructor;

final class PacedResponse extends HttpServletResponseWrapper {
    private final TransferPace pace;

    PacedResponse(HttpServletResponse response, TransferPace pace) {
        super(response);
        this.pace = pace;
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
        return new PacedOutput(super.getOutputStream(), pace);
    }

    @RequiredArgsConstructor
    private static final class PacedOutput extends ServletOutputStream {
        private final ServletOutputStream output;
        private final TransferPace pace;

        @Override
        public void write(int value) throws IOException {
            long since = pace.now();
            output.write(value);
            pace.moved(1, since);
        }

        @Override
        public void write(byte[] source, int offset, int length) throws IOException {
            long since = pace.now();
            output.write(source, offset, length);
            pace.moved(length, since);
        }

        @Override
        public void flush() throws IOException {
            output.flush();
        }

        @Override
        public void close() throws IOException {
            output.close();
        }

        @Override
        public boolean isReady() {
            return output.isReady();
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            output.setWriteListener(listener);
        }
    }
}
