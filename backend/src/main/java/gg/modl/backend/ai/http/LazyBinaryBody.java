package gg.modl.backend.ai.http;

import gg.modl.backend.ai.http.AiRequestBody.BinaryContent;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.apache.hc.client5.http.entity.mime.AbstractContentBody;
import org.apache.hc.core5.http.ContentType;

final class LazyBinaryBody extends AbstractContentBody {
    private final BinaryContent content;
    private final String fileName;

    LazyBinaryBody(BinaryContent content, ContentType contentType, String fileName) {
        super(contentType);
        this.content = content;
        this.fileName = fileName;
    }

    @Override
    public String getFilename() {
        return fileName;
    }

    @Override
    public void writeTo(OutputStream output) throws IOException {
        try (InputStream input = content.open()) {
            input.transferTo(output);
        }
    }

    @Override
    public long getContentLength() {
        return content.length();
    }
}
