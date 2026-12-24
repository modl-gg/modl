package gg.modl.backend.transcription.job;

import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.transcription.audio.AudioDecodeException;
import gg.modl.backend.transcription.audio.AudioFormatException;
import gg.modl.backend.transcription.audio.SpeechRequest;
import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.protocol.TranscriptSegments;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.protocol.TranscriptionAudio;
import gg.modl.backend.transcription.protocol.TranscriptionClients;
import gg.modl.backend.transcription.protocol.TranscriptionRequest;
import gg.modl.backend.transcription.protocol.TranscriptionTimeouts;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.voice.format.TimeSpan;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class LiveSpeechTranscriber {
    static final String REQUEST_NAME = "live";

    private final TranscriptionSettingsService settings;
    private final TranscriptionUsage usage;
    private final TranscriptionClients clients;
    private final TranscriptionAudioPreparer preparer;
    private final TranscriptionHintSource hintSource;

    public Optional<LiveTranscription> transcribe(LiveSpeech speech) {
        Optional<TranscriptionConnection> usable = settings.usable();
        if (usable.isEmpty()) {
            return Optional.empty();
        }
        TranscriptionConnection connection = usable.get();
        List<TimeSpan> spans = SpeechSpans.merged(speech.spans());
        List<SpeechRequest> requests;
        try {
            byte[] audio = speech.oggOpus().toByteArray();
            requests = SpeechTranscripts.requests(connection.provider(), audio, 0, audio.length, speech.plugin(), spans);
        } catch (AudioFormatException invalid) {
            log.debug("Live speech could not be prepared for transcription");
            return Optional.empty();
        }
        if (requests.isEmpty()) {
            return Optional.empty();
        }
        UsageGuard.Admission admission = usage.admit(TranscriptionLane.LIVE, connection.provider(),
            requests.stream().map(SpeechRequest::durationMs).toList());
        Optional<UsageGuard.Admitted> granted = admission.granted();
        if (granted.isEmpty()) {
            log.debug("Live transcription skipped: refusal {}", admission.refusal());
            return Optional.empty();
        }
        try (UsageGuard.Admitted admitted = granted.get()) {
            return transcribe(connection, speech, spans, requests, admitted);
        }
    }

    private Optional<LiveTranscription> transcribe(TranscriptionConnection connection, LiveSpeech speech, List<TimeSpan> spans,
                                                   List<SpeechRequest> requests, UsageGuard.Admitted admitted) {
        TranscriptionProviderDefinition provider = connection.provider();
        List<String> hints = hintSource.hints(connection, List.of(speech.speakerName()), speech.serverName());
        List<Segment> segments = new ArrayList<>();
        String language = null;
        long billedSeconds = 0;
        try {
            for (int part = 0; part < requests.size(); part++) {
                SpeechRequest request = requests.get(part);
                TranscriptionAudio audio = preparer.prepare(provider, request.oggOpus(), request.durationMs(), REQUEST_NAME + "-" + part);
                TranscriptSegments result = clients.forProtocol(provider.protocol())
                    .transcribe(connection, new TranscriptionRequest(audio, hints), AiDeadline.after(TranscriptionTimeouts.RESPONSE));
                UsageUnit.AudioSeconds charge = TranscriptionUsage.requestCharge(provider, request.durationMs());
                admitted.spent(charge);
                billedSeconds += charge.seconds();
                segments.addAll(SpeechTranscripts.onClipTimeline(result, request.offsets()));
                language = language == null ? result.language() : language;
            }
        } catch (AiCallFailedException failed) {
            admitted.failed(failed.failure().kind());
            log.info("Live transcription failed: provider {}, kind {}", provider.id(), failed.failure().kind());
            return Optional.empty();
        } catch (AudioDecodeException failed) {
            admitted.released();
            log.info("Live speech could not be decoded for transcription: kind {}", failed.kind());
            return Optional.empty();
        }
        admitted.succeeded();
        return Optional.of(new LiveTranscription(SpeechTranscripts.of(connection, segments, spans, hints, language), billedSeconds));
    }
}
