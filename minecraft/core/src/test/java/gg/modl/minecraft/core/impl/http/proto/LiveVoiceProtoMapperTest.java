package gg.modl.minecraft.core.impl.http.proto;

import com.buf.validate.ValidateProto;
import gg.modl.minecraft.api.http.request.DisruptiveMicrophone;
import gg.modl.minecraft.api.http.request.VoiceSegmentData;
import gg.modl.minecraft.api.http.request.VoiceSegmentData.SpeechSpan;
import gg.modl.proto.modl.v1.VoiceActivityBatchRequest;
import gg.modl.proto.modl.v1.VoiceLogEntry;
import gg.modl.proto.modl.v1.VoiceLogKind;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSegmentUpload;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LiveVoiceProtoMapperTest {
    private static final UUID SPEAKER = UUID.fromString("8f0c4c9e-5b6a-4a51-9a3f-1d2e3c4b5a69");

    @Test
    void aSegmentKeepsItsAudioSpansAndOrigin() {
        ByteBuffer audio = ByteBuffer.wrap(new byte[]{1, 2, 3}).asReadOnlyBuffer();

        VoiceSegmentUpload upload = LiveVoiceProtoMapper.toProto(VoiceSegmentData.builder()
                .speaker(SPEAKER).serverName("survival").startedAtMs(1_000L).durationMs(12_000).oggOpus(audio)
                .spans(Collections.singletonList(new SpeechSpan(0, 12_000)))
                .voicePluginKind("VOICE_PLUGIN_KIND_PLASMO_VOICE").voicePluginVersion("2.1.4").minecraftVersion("1.21.11")
                .build());

        assertEquals(SPEAKER.toString(), upload.getSpeakerUuid());
        assertEquals("survival", upload.getServerName());
        assertEquals(1_000L, upload.getStartedAtMs());
        assertEquals(12_000, upload.getDurationMs());
        assertArrayEquals(new byte[]{1, 2, 3}, upload.getOggOpus().toByteArray());
        assertEquals(3, audio.remaining());
        assertEquals(1, upload.getSpansCount());
        assertEquals(12_000, upload.getSpans(0).getEndMs());
        assertEquals(VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE, upload.getVoicePlugin().getKind());
        assertEquals("1.21.11", upload.getMcVersion());
    }

    @Test
    void microphoneActivityIsBoundedToWhatTheWireContractTakes() {
        VoiceActivityBatchRequest batch = LiveVoiceProtoMapper.toProto(Collections.singletonList(
                new DisruptiveMicrophone(SPEAKER, "survival", 1_000L, Long.MAX_VALUE)));

        assertEquals(1, batch.getEntriesCount());
        assertEquals(VoiceLogKind.VOICE_LOG_KIND_DISRUPTIVE, batch.getEntries(0).getKind());
        assertEquals(longestContinuousMs(), batch.getEntries(0).getContinuousMs());
    }

    private static int longestContinuousMs() {
        return VoiceLogEntry.getDescriptor().findFieldByName("continuous_ms")
                .getOptions().getExtension(ValidateProto.field).getUint32().getLte();
    }
}
