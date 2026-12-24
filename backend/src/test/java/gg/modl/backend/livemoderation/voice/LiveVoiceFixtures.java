package gg.modl.backend.livemoderation.voice;

import com.google.protobuf.ByteString;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.transcription.job.SpeechTranscript;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSegmentUpload;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.voice.format.OggOpusTrackWriter;
import gg.modl.voice.format.OpusSilence;
import gg.modl.voice.format.OpusTrackInfo;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceFormatException;
import gg.modl.voice.format.VoiceLimits;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

final class LiveVoiceFixtures {
    static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    static final String SPEAKER = "00000000-0000-4000-8000-000000000001";
    static final int DURATION_MS = 2_000;
    static final int SPEECH_START_MS = 200;
    static final int SPEECH_END_MS = 700;
    private static final int FRAME_MS = 20;
    private static final int PACKETS = 25;

    private LiveVoiceFixtures() {
    }

    static LiveModerationSettings settings(LiveVoiceMode mode, LiveVoiceScope scope, LiveRuleDocument rules) {
        return new LiveModerationSettings(LiveChatMode.OFF, mode, 1L, rules, LiveScreenPolicy.DEFAULTS, LiveEscalationPolicy.DEFAULTS,
            LiveOutcomePolicy.DEFAULTS, LiveRaidPolicy.DEFAULTS, new LiveVoicePolicy(scope, LiveVoicePolicy.WatchedCriteria.DEFAULTS));
    }

    static LiveModerationSettings settings(LiveVoiceMode mode) {
        return settings(mode, LiveVoiceScope.WATCHED, LiveRuleDocument.DEFAULTS);
    }

    static byte[] speech() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            OggOpusTrackWriter writer = new OggOpusTrackWriter(out, 1, 1, DURATION_MS, VoiceLimits.MAX_SVC_PACKET_BYTES);
            byte[] packet = OpusSilence.packet(1, 1);
            for (int index = 0; index < PACKETS; index++) {
                writer.packet(SPEECH_START_MS + (long) index * FRAME_MS, packet, 0, packet.length);
            }
            writer.finish();
            return out.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    static VoiceSegmentUpload.Builder upload() {
        return VoiceSegmentUpload.newBuilder()
            .setSpeakerUuid(SPEAKER)
            .setServerName("lobby")
            .setStartedAtMs(NOW.minusSeconds(3).toEpochMilli())
            .setDurationMs(DURATION_MS)
            .addSpans(VoiceSpan.newBuilder().setStartMs(SPEECH_START_MS).setEndMs(SPEECH_END_MS))
            .setOggOpus(ByteString.copyFrom(speech()))
            .setVoicePlugin(VoicePlugin.newBuilder().setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27"))
            .setMcVersion("1.21.11");
    }

    static LiveSegment segment() {
        return segment(ServerKeyScope.BEHIND_PROXY, NOW);
    }

    static LiveSegment segment(ServerKeyScope scope, Instant receivedAt) {
        byte[] audio = speech();
        OpusTrackInfo track;
        try {
            track = VoiceClipScan.scanSegment(audio, 0, audio.length, VoiceLimits.MAX_SVC_PACKET_BYTES);
        } catch (VoiceFormatException invalid) {
            throw new IllegalStateException(invalid);
        }
        VoiceSegmentUpload upload = upload().build();
        return new LiveSegment(SPEAKER, "lobby", receivedAt.minusSeconds(3), DURATION_MS, track, upload.getOggOpus(),
            List.of(new TimeSpan(SPEECH_START_MS, SPEECH_END_MS)), upload.getVoicePlugin(), upload.getMcVersion(), "key-lobby", scope,
            receivedAt);
    }

    static SpeechTranscript transcript(String... texts) {
        List<TranscriptLine> lines = new ArrayList<>();
        for (int index = 0; index < texts.length; index++) {
            lines.add(new TranscriptLine(index, SPEECH_START_MS + index * 100L, SPEECH_START_MS + index * 100L + 90, texts[index], 0.05,
                false, false));
        }
        return new SpeechTranscript("speaches", "whisper", "en", true, true, false, lines);
    }
}
