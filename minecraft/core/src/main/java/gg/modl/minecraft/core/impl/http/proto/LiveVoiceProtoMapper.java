package gg.modl.minecraft.core.impl.http.proto;

import com.google.protobuf.ByteString;
import gg.modl.minecraft.api.http.request.DisruptiveMicrophone;
import gg.modl.minecraft.api.http.request.VoiceSegmentData;
import gg.modl.proto.modl.v1.VoiceActivityBatchRequest;
import gg.modl.proto.modl.v1.VoiceLogEntry;
import gg.modl.proto.modl.v1.VoiceLogKind;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSegmentUpload;
import gg.modl.proto.modl.v1.VoiceSpan;

import java.util.List;

public final class LiveVoiceProtoMapper {
    static final long MAX_CONTINUOUS_MS = 86_400_000L;
    static final long MAX_BYTES_PER_SECOND = 1_000_000L;

    private LiveVoiceProtoMapper() {
    }

    public static VoiceSegmentUpload toProto(VoiceSegmentData segment) {
        VoiceSegmentUpload.Builder upload = VoiceSegmentUpload.newBuilder()
                .setSpeakerUuid(segment.getSpeaker().toString())
                .setServerName(segment.getServerName())
                .setStartedAtMs(segment.getStartedAtMs())
                .setDurationMs(segment.getDurationMs())
                .setOggOpus(ByteString.copyFrom(segment.getOggOpus().duplicate()))
                .setVoicePlugin(VoicePlugin.newBuilder()
                        .setKind(VoicePluginKind.valueOf(segment.getVoicePluginKind()))
                        .setVersion(segment.getVoicePluginVersion()))
                .setMcVersion(segment.getMinecraftVersion());
        for (VoiceSegmentData.SpeechSpan span : segment.getSpans()) {
            upload.addSpans(VoiceSpan.newBuilder().setStartMs(span.getStartMs()).setEndMs(span.getEndMs()));
        }
        return upload.build();
    }

    public static VoiceActivityBatchRequest toProto(List<DisruptiveMicrophone> microphones) {
        VoiceActivityBatchRequest.Builder batch = VoiceActivityBatchRequest.newBuilder();
        for (DisruptiveMicrophone microphone : microphones) {
            batch.addEntries(VoiceLogEntry.newBuilder()
                    .setUuid(microphone.getPlayer().toString())
                    .setServer(microphone.getServerName())
                    .setStartedAt(microphone.getStartedAtMs())
                    .setKind(VoiceLogKind.VOICE_LOG_KIND_DISRUPTIVE)
                    .setContinuousMs((int) Math.min(MAX_CONTINUOUS_MS, microphone.getContinuousMs()))
                    .setBytesPerSecond((int) Math.min(MAX_BYTES_PER_SECOND, microphone.getBytesPerSecond())));
        }
        return batch.build();
    }
}
