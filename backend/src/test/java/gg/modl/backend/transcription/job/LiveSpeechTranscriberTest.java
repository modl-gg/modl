package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.protobuf.ByteString;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.audio.OpusToWav;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceFormatException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveSpeechTranscriberTest {
    private static final long SPEECH_MS = 500;
    private static final String ANSWER = "{\"text\":\"you banana\",\"language\":\"english\",\"segments\":[{\"start\":0.0,\"end\":0.4,"
        + "\"text\":\"you banana\",\"no_speech_prob\":0.05,\"avg_logprob\":-0.2}]}";

    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final TranscriptionUsage usage = mock(TranscriptionUsage.class);
    private final TranscriptionHintSource hints = mock(TranscriptionHintSource.class);
    private final UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
    private final OpusToWav decoder = new OpusToWav();
    private LocalAiServer server;
    private TranscriptionConnection connection;
    private LiveSpeechTranscriber transcriber;

    @BeforeEach
    void start() throws Exception {
        server = LocalAiServer.start();
        connection = TranscriptionFixtures.connection("speaches", server, null, "whisper", List.of("en"));
        when(settings.usable()).thenReturn(Optional.of(connection));
        when(hints.hints(any(), any(), anyString())).thenReturn(List.of("Steve", "lobby"));
        when(usage.admit(any(), any(), anyLong())).thenReturn(new UsageGuard.Admission(admitted, null, false, null));
        transcriber = new LiveSpeechTranscriber(settings, usage, TranscriptionFixtures.clients(new AiConnectScopes()),
            new TranscriptionAudioPreparer(decoder), hints);
    }

    @AfterEach
    void stop() {
        server.close();
        decoder.destroy();
    }

    @Test
    void liveSpeechIsChargedToTheLiveLaneAndPlacedOnItsOwnTimeline() {
        server.json("/v1/audio/transcriptions", 200, ANSWER);

        LiveTranscription heard = transcriber.transcribe(speech()).orElseThrow();

        verify(usage).admit(TranscriptionLane.LIVE, connection.provider(), SPEECH_MS);
        verify(admitted).succeeded();
        assertThat(heard.billedSeconds()).isEqualTo(TranscriptionUsage.requestCharge(connection.provider(), SPEECH_MS).seconds());
        assertThat(heard.transcript().lines()).singleElement().satisfies(line -> {
            assertThat(line.text()).isEqualTo("you banana");
            assertThat(line.startMs()).isBetween(200L, 700L);
        });
    }

    @Test
    void anExhaustedBudgetSendsNothing() {
        when(usage.admit(any(), any(), anyLong())).thenReturn(new UsageGuard.Admission(null, AiFailureKind.DAILY_BUDGET, false, null));

        assertThat(transcriber.transcribe(speech())).isEmpty();
        assertThat(server.requests()).isEmpty();
    }

    @Test
    void aFailedCallCountsAgainstTheLane() {
        server.json("/v1/audio/transcriptions", 500, "{}");

        assertThat(transcriber.transcribe(speech())).isEmpty();
        verify(admitted).failed(AiFailureKind.PROVIDER_ERROR, TranscriptionUsage.requestCharge(connection.provider(), SPEECH_MS));
        verify(admitted, never()).succeeded();
    }

    @Test
    void nothingIsTranscribedWithoutAProvider() {
        when(settings.usable()).thenReturn(Optional.empty());

        assertThat(transcriber.transcribe(speech())).isEmpty();
        verify(usage, never()).admit(any(), any(), anyLong());
    }

    private static LiveSpeech speech() {
        byte[] archive = VoiceTestClips.staffTargetOnly();
        ArchiveEntry track;
        try {
            track = VoiceClipScan.scan(archive).track(0);
        } catch (VoiceFormatException invalid) {
            throw new IllegalStateException(invalid);
        }
        return new LiveSpeech(ByteString.copyFrom(archive, track.dataOffset(), track.size()),
            VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT, List.of(new TimeSpan(200, 200 + SPEECH_MS)), "Steve", "lobby");
    }
}
