package gg.modl.backend.transcription.probe;

import gg.modl.backend.ai.capability.CapabilityProbeGate;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.content.CappedText;
import gg.modl.backend.transcription.audio.AudioDecodeException;
import gg.modl.backend.transcription.audio.AudioFormatException;
import gg.modl.backend.transcription.audio.OggOpusReader;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.job.TranscriptionHintSource;
import gg.modl.backend.transcription.protocol.TranscriptSegments;
import gg.modl.backend.transcription.protocol.TranscriptionAudio;
import gg.modl.backend.transcription.protocol.TranscriptionClients;
import gg.modl.backend.transcription.protocol.TranscriptionRequest;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class TranscriptionProbeService {
    static final Duration PROBE_DEADLINE = Duration.ofSeconds(150);
    static final int MAX_TEXT_CHARS = 500;

    private final TranscriptionSettingsService settings;
    private final TranscriptionClients clients;
    private final TranscriptionAudioPreparer preparer;
    private final TranscriptionProbeSample sample;
    private final TranscriptionHintSource hintSource;
    private final TranscriptionUsage usage;
    private final AiConnectScopes scopes;
    private final CapabilityProbeGate gate = new CapabilityProbeGate();

    public TranscriptionProbeService(TranscriptionSettingsService settings, TranscriptionClients clients,
                                     TranscriptionAudioPreparer preparer, TranscriptionProbeSample sample,
                                     TranscriptionHintSource hintSource, TranscriptionUsage usage, AiConnectScopes scopes) {
        this.settings = settings;
        this.clients = clients;
        this.preparer = preparer;
        this.sample = sample;
        this.hintSource = hintSource;
        this.usage = usage;
        this.scopes = scopes;
    }

    public TranscriptionProbeResult test(TranscriptionConnection connection) {
        Optional<CapabilityProbeGate.Entry> entry = gate.tryEnter();
        if (entry.isEmpty()) {
            return failed(AiFailureKind.BUSY, Duration.ZERO, null);
        }
        long started = System.nanoTime();
        try (CapabilityProbeGate.Entry ignored = entry.get()) {
            return probe(connection, started);
        }
    }

    private TranscriptionProbeResult probe(TranscriptionConnection connection, long started) {
        byte[] audio = sample.bytes();
        TranscriptionAudio prepared;
        try {
            prepared = preparer.prepare(connection.provider(), audio, OggOpusReader.read(audio).durationMs(), "transcription-probe");
        } catch (AudioDecodeException failure) {
            return failed(failure.kind(), elapsed(started), null);
        } catch (AudioFormatException failure) {
            return failed(AiFailureKind.INVALID_REQUEST, elapsed(started), null);
        }
        try {
            TranscriptSegments transcript = clients.forProtocol(connection.provider().protocol())
                .transcribe(connection, new TranscriptionRequest(prepared, hintSource.hints(connection, List.of(), "")),
                    AiDeadline.after(PROBE_DEADLINE));
            Optional<AiResolvedScope> scope = scopes.latest(connection.baseUrl());
            String text = transcript.text().strip();
            if (text.isEmpty()) {
                return failed(AiFailureKind.INVALID_RESPONSE, elapsed(started), scope.orElse(null));
            }
            if (settings.recordVerified(connection, transcript.scored(), scope)) {
                usage.connectionVerified();
            }
            return new TranscriptionProbeResult(true, null, CappedText.of(text, MAX_TEXT_CHARS), elapsed(started), scope.orElse(null));
        } catch (AiCallFailedException failure) {
            return failed(failure.failure().kind(), elapsed(started), scopes.latest(connection.baseUrl()).orElse(null));
        }
    }

    private static TranscriptionProbeResult failed(AiFailureKind failure, Duration latency, @Nullable AiResolvedScope scope) {
        return new TranscriptionProbeResult(false, failure, "", latency, scope);
    }

    private static Duration elapsed(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }
}
