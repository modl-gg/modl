package gg.modl.backend.transcription.audio;

import gg.modl.backend.ai.http.AiRequestBody.BinaryContent;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.transcription.protocol.TranscriptionAudio;
import gg.modl.backend.transcription.provider.TranscriptionInput;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionAudioPreparer {
    private final OpusToWav opusToWav;

    public TranscriptionAudioPreparer(OpusToWav opusToWav) {
        this.opusToWav = opusToWav;
    }

    public TranscriptionAudio prepare(TranscriptionProviderDefinition provider, byte[] oggOpus, long durationMs, String name)
        throws AudioDecodeException {
        if (durationMs > provider.limits().maxRequestSeconds() * 1000L) {
            throw new AudioDecodeException(AiFailureKind.INVALID_REQUEST);
        }
        if (provider.input() == TranscriptionInput.WAV_ONLY) {
            long wavSeconds = wavSeconds(provider);
            if (durationMs > wavSeconds * 1000L) {
                throw new AudioDecodeException(AiFailureKind.INVALID_REQUEST);
            }
            byte[] wav = opusToWav.convert(oggOpus, wavSeconds, durationMs);
            return fitting(provider, new TranscriptionAudio(TranscriptionAudio.WAV, name + ".wav", BinaryContent.of(wav), durationMs));
        }
        return fitting(provider, new TranscriptionAudio(TranscriptionAudio.OGG, name + ".ogg", BinaryContent.of(oggOpus), durationMs));
    }

    public static long wavSeconds(TranscriptionProviderDefinition provider) {
        return Math.min(provider.limits().maxRequestSeconds(), WavWriter.secondsFitting(provider.limits().maxRequestBytes()));
    }

    private static TranscriptionAudio fitting(TranscriptionProviderDefinition provider, TranscriptionAudio audio)
        throws AudioDecodeException {
        if (audio.content().length() > provider.limits().maxRequestBytes()) {
            throw new AudioDecodeException(AiFailureKind.INVALID_REQUEST);
        }
        return audio;
    }
}
