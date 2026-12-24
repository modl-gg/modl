package gg.modl.minecraft.core.media;

import java.io.IOException;

public interface MediaUploadAuthority<R> {
    MediaUploadGrant requestUpload(R request) throws IOException;

    void confirmUpload(MediaUploadGrant grant) throws IOException;
}
