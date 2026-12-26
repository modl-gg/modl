package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.OffsetTable;
import gg.modl.voice.format.OpusTrack;
import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceFormatException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;

public final class SpeechOnlyRequestBuilder {
    private static final int STREAM_SERIAL = 0x6d6f646c;

    private SpeechOnlyRequestBuilder() {
    }

    public static Optional<SpeechRequest> build(byte[] archive, int trackOffset, int trackLength, int maxPacketBytes,
                                                List<TimeSpan> spans) throws AudioFormatException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            OpusTrack track = OpusTrack.read(archive, trackOffset, trackLength, maxPacketBytes);
            OffsetTable offsets = SpeechOnlyTrackWriter.write(out, STREAM_SERIAL, track, SpeechSpans.merged(spans));
            return offsets.sections() == 0 ? Optional.empty() : Optional.of(new SpeechRequest(out.toByteArray(), offsets));
        } catch (VoiceFormatException e) {
            throw new AudioFormatException("the track is not a valid Ogg Opus stream", e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
