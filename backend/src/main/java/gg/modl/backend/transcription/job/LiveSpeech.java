package gg.modl.backend.transcription.job;

import com.google.protobuf.ByteString;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.voice.format.TimeSpan;
import java.util.List;

public record LiveSpeech(ByteString oggOpus, VoicePluginKind plugin, List<TimeSpan> spans, String speakerName, String serverName) {
    public LiveSpeech {
        spans = List.copyOf(spans);
    }
}
