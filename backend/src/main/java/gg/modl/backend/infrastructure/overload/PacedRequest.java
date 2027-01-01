package gg.modl.backend.infrastructure.overload;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.IOException;
import lombok.RequiredArgsConstructor;

final class PacedRequest extends HttpServletRequestWrapper {
    private final TransferPace pace;

    PacedRequest(HttpServletRequest request, TransferPace pace) {
        super(request);
        this.pace = pace;
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
        return new PacedInput(super.getInputStream(), pace);
    }

    @RequiredArgsConstructor
    private static final class PacedInput extends ServletInputStream {
        private final ServletInputStream input;
        private final TransferPace pace;

        @Override
        public int read() throws IOException {
            long since = pace.now();
            int value = input.read();
            pace.moved(1, since);
            return value;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            long since = pace.now();
            int count = input.read(target, offset, length);
            pace.moved(count, since);
            return count;
        }

        @Override
        public boolean isFinished() {
            return input.isFinished();
        }

        @Override
        public boolean isReady() {
            return input.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            input.setReadListener(listener);
        }
    }
}
