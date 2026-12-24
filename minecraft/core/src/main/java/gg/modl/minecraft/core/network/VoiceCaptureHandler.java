package gg.modl.minecraft.core.network;

import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceOfferQuery;

import java.util.concurrent.CompletableFuture;

public interface VoiceCaptureHandler {
    CompletableFuture<VoiceCaptureResult> capture(VoiceCaptureRequest request);

    boolean offers(VoiceOfferQuery query);

    VoiceBufferState bufferState(VoiceBufferQuery query);

    void raiseBuffering(VoiceBufferRankRequest request);
}
