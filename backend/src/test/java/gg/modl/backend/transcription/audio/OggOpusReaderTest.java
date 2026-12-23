package gg.modl.backend.transcription.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.protocol.TranscriptionAudio;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class OggOpusReaderTest {
    @Test
    void theProbeSampleIsAMonoOpusStreamOfTwentyMillisecondFrames() throws Exception {
        OggOpusStream stream = OggOpusReader.read(TranscriptionFixtures.probeSample());

        assertThat(stream.channels()).isEqualTo(1);
        assertThat(stream.durationMs()).isBetween(1_000L, 10_000L);
        assertThat(stream.durationMs()).isCloseTo(stream.packets().size() * 20L, within(40L));
    }

    @Test
    void anythingElseIsRefused() {
        assertThatThrownBy(() -> OggOpusReader.read("RIFF....WAVE".getBytes(StandardCharsets.US_ASCII)))
            .isInstanceOf(AudioFormatException.class);
        byte[] truncated = Arrays.copyOf(TranscriptionFixtures.probeSample(), 100);
        assertThatThrownBy(() -> OggOpusReader.read(truncated)).isInstanceOf(AudioFormatException.class);
    }

    @Test
    void theDecoderWritesSixteenKilohertzMonoWav() throws Exception {
        long durationMs = OggOpusReader.read(TranscriptionFixtures.probeSample()).durationMs();
        byte[] wav = OpusToWav.decode(TranscriptionFixtures.probeSample(), 60, 0);
        ByteBuffer header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);

        assertThat(new String(wav, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(new String(wav, 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WAVE");
        assertThat(header.getShort(22)).isEqualTo((short) 1);
        assertThat(header.getInt(24)).isEqualTo(16_000);
        assertThat(header.getShort(34)).isEqualTo((short) 16);
        int samples = header.getInt(40) / 2;
        assertThat((long) samples).isCloseTo(durationMs * 16, within(16L * 40));
    }

    @Test
    void theDecoderStopsAtTheProvidersLimit() {
        assertThatThrownBy(() -> OpusToWav.decode(TranscriptionFixtures.probeSample(), 1, 0)).isInstanceOf(AudioFormatException.class);
    }

    @Test
    void wavOnlyProvidersGetWavAndOthersTheOggFile() throws Exception {
        OpusToWav decoder = new OpusToWav();
        try {
            TranscriptionAudioPreparer preparer = new TranscriptionAudioPreparer(decoder);
            byte[] sample = TranscriptionFixtures.probeSample();

            TranscriptionAudio ollama = preparer.prepare(TranscriptionFixtures.CATALOG.find("ollama").orElseThrow(), sample, 4_000, "clip");
            TranscriptionAudio groq = preparer.prepare(TranscriptionFixtures.CATALOG.find("groq").orElseThrow(), sample, 4_000, "clip");

            assertThat(ollama.contentType()).isEqualTo(TranscriptionAudio.WAV);
            assertThat(ollama.fileName()).isEqualTo("clip.wav");
            assertThat(groq.contentType()).isEqualTo(TranscriptionAudio.OGG);
            assertThat(groq.content().length()).isEqualTo(sample.length);
        } finally {
            decoder.destroy();
        }
    }

    @Test
    void wavAudioIsCappedByTheRequestSizeBeforeDecoding() {
        TranscriptionProviderDefinition ollama = TranscriptionFixtures.CATALOG.find("ollama").orElseThrow();
        long wavSeconds = TranscriptionAudioPreparer.wavSeconds(ollama);
        OpusToWav decoder = new OpusToWav();
        try {
            TranscriptionAudioPreparer preparer = new TranscriptionAudioPreparer(decoder);

            assertThat(wavSeconds).isLessThanOrEqualTo(ollama.limits().maxRequestSeconds());
            assertThat(WavWriter.HEADER_BYTES + wavSeconds * WavWriter.BYTES_PER_SECOND).isLessThanOrEqualTo(ollama.limits().maxRequestBytes());
            assertThatThrownBy(() -> preparer.prepare(ollama, new byte[0], (wavSeconds + 1) * 1000, "clip"))
                .isInstanceOfSatisfying(AudioDecodeException.class, failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.INVALID_REQUEST));
        } finally {
            decoder.destroy();
        }
    }

    @Test
    void audioLongerThanTheProviderAcceptsIsRefusedBeforeDecoding() {
        OpusToWav decoder = new OpusToWav();
        try {
            TranscriptionAudioPreparer preparer = new TranscriptionAudioPreparer(decoder);

            assertThatThrownBy(() -> preparer.prepare(TranscriptionFixtures.CATALOG.find("groq").orElseThrow(),
                TranscriptionFixtures.probeSample(), 2_000_000, "clip"))
                .isInstanceOfSatisfying(AudioDecodeException.class, failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.INVALID_REQUEST));
        } finally {
            decoder.destroy();
        }
    }
}
