package gg.modl.minecraft.core.media;

import java.io.IOException;

public interface MediaUploadKind<R> {
    String label();

    String initPath();

    String confirmPath(String mediaId);

    String contentType();

    byte[] encode(R request);

    MediaUploadGrant parseGrant(byte[] body) throws IOException;
}
