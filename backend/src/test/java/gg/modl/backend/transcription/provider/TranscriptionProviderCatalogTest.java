package gg.modl.backend.transcription.provider;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.VoiceLimits;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class TranscriptionProviderCatalogTest {
    private static final long LONGEST_REQUEST_MS = VoiceLimits.MAX_DURATION_MS
        + (long) SpeechOnlyTrackWriter.JOIN_MS * (VoiceLimits.MAX_SPANS_PER_TRACK - 1);

    @ParameterizedTest
    @MethodSource("providers")
    void theLongestAndLargestTrackFitsIntoOneRequest(TranscriptionProviderDefinition provider) {
        assertThat(LONGEST_REQUEST_MS).isLessThanOrEqualTo(provider.limits().maxRequestSeconds() * 1000L);
        if (provider.input() == TranscriptionInput.WAV_ONLY) {
            assertThat(LONGEST_REQUEST_MS).isLessThanOrEqualTo(TranscriptionAudioPreparer.wavSeconds(provider) * 1000L);
        } else {
            assertThat(VoiceLimits.MAX_COMPRESSED_BYTES).isLessThanOrEqualTo(provider.limits().maxRequestBytes());
        }
    }

    static List<TranscriptionProviderDefinition> providers() {
        return new TranscriptionProviderCatalog().all();
    }
}
