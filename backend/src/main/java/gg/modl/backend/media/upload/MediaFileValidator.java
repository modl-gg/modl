package gg.modl.backend.media.upload;

import java.io.IOException;
import java.io.InputStream;

@FunctionalInterface
public interface MediaFileValidator<U extends PendingUpload, V> {
    MediaFileCheck<V> check(U upload, InputStream file, long size) throws IOException;
}
