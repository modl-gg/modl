package gg.modl.minecraft.core.voice.capture;

import com.google.protobuf.InvalidProtocolBufferException;
import gg.modl.minecraft.core.media.MediaUploadGrant;
import gg.modl.minecraft.core.media.MediaUploadKind;
import gg.modl.proto.modl.v1.VoiceClipUploadRequest;
import gg.modl.proto.modl.v1.VoiceClipUploadResponse;

import java.io.IOException;

public final class VoiceUploadKind implements MediaUploadKind<VoiceClipUploadRequest> {
    public static final VoiceUploadKind INSTANCE = new VoiceUploadKind();
    private static final String INIT_PATH = "/v3/minecraft/voice-clips/upload";
    private static final String CLIPS_PATH = "/v3/minecraft/voice-clips/";
    private static final String CONFIRM_SUFFIX = "/confirm";

    private VoiceUploadKind() {
    }

    @Override
    public String label() {
        return "voice clip";
    }

    @Override
    public String initPath() {
        return INIT_PATH;
    }

    @Override
    public String confirmPath(String mediaId) {
        return CLIPS_PATH + mediaId + CONFIRM_SUFFIX;
    }

    @Override
    public String contentType() {
        return "application/x-protobuf";
    }

    @Override
    public byte[] encode(VoiceClipUploadRequest request) {
        return request.toByteArray();
    }

    @Override
    public MediaUploadGrant parseGrant(byte[] body) throws IOException {
        VoiceClipUploadResponse response;
        try {
            response = VoiceClipUploadResponse.parseFrom(body);
        } catch (InvalidProtocolBufferException malformed) {
            throw new IOException("Malformed voice clip upload response", malformed);
        }
        if (response.getClipId().isEmpty() || response.getUploadUrl().isEmpty()) {
            throw new IOException("The voice clip upload response names no clip or URL");
        }
        return new MediaUploadGrant(response.getClipId(), response.getUploadUrl(), null, response.getHeadersMap());
    }
}
