package gg.modl.backend.infrastructure.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.core5.http.HttpEntity;
import org.jspecify.annotations.Nullable;

public final class BoundedBody {
    private static final int READ_CHUNK = 8192;

    private BoundedBody() {
    }

    public static byte[] read(HttpUriRequestBase request, @Nullable HttpEntity entity, int limit) throws IOException {
        if (entity == null) {
            return new byte[0];
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (InputStream content = entity.getContent()) {
            byte[] chunk = new byte[READ_CHUNK];
            int read;
            while ((read = content.read(chunk)) != -1) {
                if (read > limit - body.size()) {
                    request.abort();
                    throw new TooLargeException(limit);
                }
                body.write(chunk, 0, read);
            }
        }
        return body.toByteArray();
    }

    public static final class TooLargeException extends IOException {
        private TooLargeException(int limit) {
            super("The response is larger than " + limit + " bytes");
        }
    }
}
