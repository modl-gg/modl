package gg.modl.backend.ai.http;

import gg.modl.backend.ai.http.AiRequestBody.BinaryContent;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.AbstractHttpEntity;

final class LazyBinaryEntity extends AbstractHttpEntity {
    private final BinaryContent content;

    LazyBinaryEntity(BinaryContent content, ContentType contentType) {
        super(contentType, null);
        this.content = content;
    }

    @Override
    public InputStream getContent() throws IOException {
        return content.open();
    }

    @Override
    public void writeTo(OutputStream output) throws IOException {
        try (InputStream input = content.open()) {
            input.transferTo(output);
        }
    }

    @Override
    public boolean isRepeatable() {
        return true;
    }

    @Override
    public boolean isStreaming() {
        return false;
    }

    @Override
    public long getContentLength() {
        return content.length();
    }

    @Override
    public void close() {
    }
}
