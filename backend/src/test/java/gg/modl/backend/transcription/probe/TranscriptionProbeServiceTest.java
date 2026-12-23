package gg.modl.backend.transcription.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.audio.OpusToWav;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class TranscriptionProbeServiceTest {
    private static final String OPENAI_ANSWER = "{\"text\":\"the probe phrase\"}";
    private static final String DEEPGRAM_ANSWER = "{\"results\":{\"utterances\":[{\"start\":0,\"end\":1,\"transcript\":\"the probe phrase\"}]}}";

    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final AiConnectScopes scopes = new AiConnectScopes();
    private final OpusToWav decoder = new OpusToWav();
    private final TranscriptionProbeService probe = new TranscriptionProbeService(settings, TranscriptionFixtures.clients(scopes),
        new TranscriptionAudioPreparer(decoder), new TranscriptionProbeSample(), scopes);

    @AfterEach
    void stopDecoder() {
        decoder.destroy();
    }

    @ParameterizedTest
    @ValueSource(strings = {"openai", "groq", "mistral", "speaches", "ollama", "whisper-cpp", "vllm", "localai", "custom"})
    void everyOpenAiCompatibleProviderReturnsTheStubText(String provider) throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, OPENAI_ANSWER);
            TranscriptionConnection connection = TranscriptionFixtures.connection(provider, server, "key", "model-a", List.of());

            TranscriptionProbeResult result = probe.test(connection);

            assertThat(result.success()).isTrue();
            assertThat(result.text()).isEqualTo("the probe phrase");
            assertThat(result.resolvedScope()).isEqualTo(AiResolvedScope.LOCAL);
            verify(settings).recordVerified(eq(connection), eq(Optional.of(AiResolvedScope.LOCAL)));
        }
    }

    @Test
    void ollamaReceivesTheProbeAsWav() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, OPENAI_ANSWER);

            probe.test(TranscriptionFixtures.connection("ollama", server, null, "gemma4:e2b", List.of()));

            String body = server.requests().getFirst().body();
            assertThat(body).contains("filename=\"transcription-probe.wav\"").contains("Content-Type: audio/wav").contains("RIFF")
                .contains("WAVE");
        }
    }

    @Test
    void deepgramReturnsTheStubText() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/listen", 200, DEEPGRAM_ANSWER);

            TranscriptionProbeResult result = probe.test(TranscriptionFixtures.connection("deepgram", server, "dg", "nova-3", List.of()));

            assertThat(result.success()).isTrue();
            assertThat(result.text()).isEqualTo("the probe phrase");
            assertThat(server.requests().getFirst().header("Content-Type")).isEqualTo("audio/ogg");
        }
    }

    @Test
    void geminiReturnsTheStubText() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/v1/models/gemini-2.5-flash:generateContent", exchange -> {
                String instruction = server.requests().getLast().body();
                int start = instruction.indexOf("set nonce to ") + "set nonce to ".length();
                String nonce = instruction.substring(start, instruction.indexOf(',', start));
                LocalAiServer.respond(exchange, 200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"nonce\\\":\\\"" + nonce
                    + "\\\",\\\"segments\\\":[{\\\"start_seconds\\\":0,\\\"end_seconds\\\":1,\\\"text\\\":\\\"the probe phrase\\\"}]}\"}]}}]}");
            });

            TranscriptionProbeResult result = probe.test(TranscriptionFixtures.connection("gemini", server, "g", "gemini-2.5-flash",
                List.of()));

            assertThat(result.success()).isTrue();
            assertThat(result.text()).isEqualTo("the probe phrase");
        }
    }

    @Test
    void anEmptyTranscriptFailsTheTest() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, "{\"text\":\"\"}");

            TranscriptionProbeResult result = probe.test(TranscriptionFixtures.connection("speaches", server, null, "tiny", List.of()));

            assertThat(result.success()).isFalse();
            assertThat(result.failure()).isEqualTo(AiFailureKind.INVALID_RESPONSE);
            verify(settings, never()).recordVerified(any(), any());
        }
    }

    @Test
    void aRejectedKeyIsReportedWithTheUpstreamStatus() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 401, "{\"error\":{\"message\":\"Invalid API key\"}}");

            TranscriptionProbeResult result = probe.test(TranscriptionFixtures.connection("groq", server, "bad", "whisper", List.of()));

            assertThat(result.success()).isFalse();
            assertThat(result.failure()).isEqualTo(AiFailureKind.AUTH);
        }
    }
}
