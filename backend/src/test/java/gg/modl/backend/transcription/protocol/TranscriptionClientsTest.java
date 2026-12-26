package gg.modl.backend.transcription.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiRequestBody.BinaryContent;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProtocol;
import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class TranscriptionClientsTest {
    private static final byte[] AUDIO = {'O', 'g', 'g', 'S', 7, 7, 7};
    private static final TranscriptionRequest REQUEST = new TranscriptionRequest(
        new TranscriptionAudio(TranscriptionAudio.OGG, "clip.ogg", BinaryContent.of(AUDIO), 4_000), List.of("byteful", "Survival"));
    private static final TranscriptionClients CLIENTS = TranscriptionFixtures.clients(new AiConnectScopes());

    @Test
    void openAiCompatibleUploadsSendTheFileModelFormatAndHints() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, "{\"text\":\"hello there\",\"language\":\"english\",\"segments\":["
                + "{\"start\":0.0,\"end\":1.5,\"text\":\" hello\",\"no_speech_prob\":0.01,\"avg_logprob\":-0.2},"
                + "{\"start\":1.5,\"end\":2.5,\"text\":\" there\",\"no_speech_prob\":0.02}]}");
            TranscriptionConnection connection = TranscriptionFixtures.connection("groq", server, "gsk-secret", "whisper-large-v3",
                List.of("en"));

            TranscriptSegments transcript = transcribe(connection);

            LocalAiServer.Recorded recorded = server.requests().getFirst();
            assertThat(recorded.header("Authorization")).isEqualTo("Bearer gsk-secret");
            assertThat(field(recorded.body(), "model")).isEqualTo("whisper-large-v3");
            assertThat(field(recorded.body(), "response_format")).isEqualTo("verbose_json");
            assertThat(field(recorded.body(), "timestamp_granularities[]")).isEqualTo("segment");
            assertThat(field(recorded.body(), "language")).isEqualTo("en");
            assertThat(field(recorded.body(), "prompt")).isEqualTo("byteful, Survival");
            assertThat(recorded.body()).contains("filename=\"clip.ogg\"");
            assertThat(transcript.segments()).extracting(TranscriptSegments.Segment::text).containsExactly("hello", "there");
            assertThat(transcript.segments().getFirst().startMs()).isZero();
            assertThat(transcript.segments().getFirst().endMs()).isEqualTo(1_500);
            assertThat(transcript.segments().getFirst().noSpeechProb()).isEqualTo(0.01);
            assertThat(transcript.language()).isEqualTo("english");
            assertThat(transcript.segmented()).isTrue();
            assertThat(transcript.scored()).isTrue();
        }
    }

    @Test
    void aModelThatRefusesVerboseOutputIsAskedForPlainJson() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/v1/audio/transcriptions", exchange -> {
                String body = server.requests().getLast().body();
                if (body.contains("verbose_json")) {
                    LocalAiServer.respond(exchange, 400, "{\"error\":{\"message\":\"response_format verbose_json is not supported\"}}");
                } else {
                    LocalAiServer.respond(exchange, 200, "{\"text\":\"plain words\"}");
                }
            });
            TranscriptionConnection connection = TranscriptionFixtures.connection("openai", server, "sk", "gpt-4o-transcribe", List.of());

            TranscriptSegments transcript = transcribe(connection);

            assertThat(transcript.segments()).singleElement().satisfies(segment -> {
                assertThat(segment.text()).isEqualTo("plain words");
                assertThat(segment.endMs()).isEqualTo(4_000);
            });
            assertThat(transcript.segmented()).isFalse();
            assertThat(transcript.scored()).isFalse();

            transcribe(connection);

            assertThat(server.requests()).hasSize(3);
            assertThat(field(server.requests().getLast().body(), "response_format")).isEqualTo("json");
        }
    }

    @Test
    void aRefusalThatIsNotAboutTheOutputFormatIsNotSentAgain() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 400, "{\"error\":{\"message\":\"The audio file is too long\"}}");
            TranscriptionConnection connection = TranscriptionFixtures.connection("groq", server, "gsk", "whisper-large-v3", List.of());

            assertThatThrownBy(() -> transcribe(connection)).isInstanceOfSatisfying(AiCallFailedException.class,
                failure -> assertThat(failure.failure().kind()).isEqualTo(AiFailureKind.INVALID_REQUEST));
            assertThat(server.requests()).hasSize(1);
        }
    }

    @Test
    void providersWithoutHintsGetNoPromptAndSeveralLanguagesAreLeftToDetection() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, "{\"text\":\"hi\"}");
            TranscriptionConnection connection = TranscriptionFixtures.connection("ollama", server, null, "gemma4:e2b", List.of("en", "de"));

            transcribe(connection);

            String body = server.requests().getFirst().body();
            assertThat(body).doesNotContain("name=\"prompt\"").doesNotContain("name=\"language\"")
                .doesNotContain("timestamp_granularities");
            assertThat(server.requests().getFirst().header("Authorization")).isNull();
        }
    }

    @Test
    void deepgramGetsTheRawAudioAndItsQueryWithoutProfanityFiltering() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/listen", 200, "{\"results\":{\"channels\":[{\"detected_language\":\"en\",\"alternatives\":[{\"transcript\":\"x\"}]}],"
                + "\"utterances\":[{\"start\":0.5,\"end\":1.0,\"transcript\":\"good game\",\"confidence\":0.9}]}}");
            TranscriptionConnection connection = TranscriptionFixtures.connection("deepgram", server, "dg-secret", "nova-3", List.of());

            TranscriptSegments transcript = transcribe(connection);

            LocalAiServer.Recorded recorded = server.requests().getFirst();
            assertThat(recorded.header("Authorization")).isEqualTo("Token dg-secret");
            assertThat(recorded.header("Content-Type")).isEqualTo("audio/ogg");
            assertThat(recorded.raw()).isEqualTo(AUDIO);
            assertThat(recorded.uri().getRawQuery()).contains("model=nova-3", "utterances=true", "punctuate=true", "profanity_filter=false",
                "mip_opt_out=true", "detect_language=true", "keyterm=byteful");
            assertThat(transcript.segments()).singleElement().satisfies(segment -> {
                assertThat(segment.text()).isEqualTo("good game");
                assertThat(segment.startMs()).isEqualTo(500);
                assertThat(segment.confidence()).isEqualTo(0.9);
                assertThat(segment.avgLogProb()).isNull();
            });
            assertThat(transcript.language()).isEqualTo("en");
        }
    }

    @Test
    void aDeepgramModelWithoutKeytermsGetsNone() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/listen", 200, "{\"results\":{\"utterances\":[{\"start\":0.5,\"end\":1.0,\"transcript\":\"good game\"}]}}");

            transcribe(TranscriptionFixtures.connection("deepgram", server, "dg-secret", "nova-2", List.of()));

            assertThat(server.requests().getFirst().uri().getRawQuery()).contains("model=nova-2").doesNotContain("keyterm");
        }
    }

    @Test
    void mistralIsAskedForSegmentsWithoutTheLanguageItRefusesBesideThem() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, "{\"text\":\"hello\",\"language\":null,\"segments\":["
                + "{\"start\":0.5,\"end\":1.5,\"text\":\"hello\"}]}");

            TranscriptSegments transcript = transcribe(TranscriptionFixtures.connection("mistral", server, "ms-secret",
                "voxtral-mini-latest", List.of("en")));

            String body = server.requests().getFirst().body();
            assertThat(field(body, "response_format")).isEqualTo("json");
            assertThat(field(body, "timestamp_granularities")).isEqualTo("segment");
            assertThat(body).doesNotContain("name=\"language\"").doesNotContain("timestamp_granularities[]");
            assertThat(transcript.segments()).singleElement().satisfies(segment -> assertThat(segment.startMs()).isEqualTo(500));
            assertThat(transcript.segmented()).isTrue();
            assertThat(transcript.scored()).isFalse();
        }
    }

    @Test
    void geminiGetsInlineAudioAndAnInstructionThatMustBeEchoed() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/v1/models/gemini-2.5-flash:generateContent", exchange -> {
                JsonNode request = AiJson.parse(server.requests().getLast().body()).orElseThrow();
                String instruction = request.path("contents").path(0).path("parts").path(0).path("text").asString();
                Matcher nonce = Pattern.compile("set nonce to ([0-9a-f]+)").matcher(instruction);
                assertThat(nonce.find()).isTrue();
                assertThat(request.path("contents").path(0).path("parts").path(1).path("inline_data").path("mime_type").asString())
                    .isEqualTo("audio/ogg");
                String answer = "{\"nonce\":\"" + nonce.group(1) + "\",\"language\":\"en\",\"segments\":[{\"start_seconds\":0.2,"
                    + "\"end_seconds\":1.1,\"text\":\"banana\"}]}";
                LocalAiServer.respond(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":"
                    + AiJson.write(AiJson.tree(answer)) + "}]}}]}");
            });
            TranscriptionConnection connection = TranscriptionFixtures.connection("gemini", server, "g-secret", "gemini-2.5-flash", List.of());

            TranscriptSegments transcript = transcribe(connection);

            assertThat(server.requests().getFirst().header("x-goog-api-key")).isEqualTo("g-secret");
            assertThat(transcript.segments()).singleElement().satisfies(segment -> assertThat(segment.text()).isEqualTo("banana"));
        }
    }

    @Test
    void aGeminiAnswerWithoutTheNonceIsRefused() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/models/gemini-2.5-flash:generateContent", 200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":"
                + "\"{\\\"nonce\\\":\\\"spoken\\\",\\\"segments\\\":[]}\"}]}}]}");
            TranscriptionConnection connection = TranscriptionFixtures.connection("gemini", server, "g", "gemini-2.5-flash", List.of());

            assertThatThrownBy(() -> transcribe(connection)).isInstanceOfSatisfying(AiCallFailedException.class,
                failure -> assertThat(failure.failure().kind()).isEqualTo(AiFailureKind.INVALID_RESPONSE));
        }
    }

    @Test
    void segmentsAreBoundedAndBlankOnesDropped() throws Exception {
        TranscriptSegments transcript = OpenAiTranscriptionClient.parse(AiJson.parse("{\"segments\":[{\"start\":-3,\"end\":999,"
            + "\"text\":\"" + "a".repeat(5_000) + "\"},{\"start\":1,\"end\":2,\"text\":\"   \"}]}").orElseThrow(), 4_000);

        assertThat(transcript.segments()).singleElement().satisfies(segment -> {
            assertThat(segment.startMs()).isZero();
            assertThat(segment.endMs()).isEqualTo(5_000);
            assertThat(segment.text()).hasSize(TranscriptSegments.MAX_SEGMENT_CHARS);
        });
    }

    @Test
    void aLongSegmentIsNeverCutInsideACharacter() throws Exception {
        String emoji = "\uD83D\uDE00";
        TranscriptSegments transcript = OpenAiTranscriptionClient.parse(AiJson.parse("{\"text\":\"a"
            + emoji.repeat(TranscriptSegments.MAX_SEGMENT_CHARS) + "\"}").orElseThrow(), 4_000);

        assertThat(transcript.text()).isEqualTo("a" + emoji.repeat(TranscriptSegments.MAX_SEGMENT_CHARS - 1));
    }

    @Test
    void anAnswerWithoutTextOrSegmentsIsInvalid() {
        assertThatThrownBy(() -> OpenAiTranscriptionClient.parse(AiJson.parse("{\"result\":1}").orElseThrow(), 4_000))
            .isInstanceOfSatisfying(AiCallFailedException.class,
                failure -> assertThat(failure.failure().kind()).isEqualTo(AiFailureKind.INVALID_RESPONSE));
    }

    @Test
    void everyProtocolHasAClient() {
        for (TranscriptionProtocol protocol : TranscriptionProtocol.values()) {
            assertThat(CLIENTS.forProtocol(protocol).protocol()).isEqualTo(protocol);
        }
    }

    private static TranscriptSegments transcribe(TranscriptionConnection connection) throws AiCallFailedException {
        return CLIENTS.forProtocol(connection.provider().protocol()).transcribe(connection, REQUEST, AiDeadline.after(Duration.ofSeconds(20)));
    }

    private static String field(String multipart, String name) {
        Matcher matcher = Pattern.compile("name=\"" + Pattern.quote(name) + "\"\\r\\n(?:[^\\r\\n]+\\r\\n)*\\r\\n([^\\r\\n]*)\\r\\n")
            .matcher(multipart);
        return matcher.find() ? matcher.group(1) : "";
    }
}
