package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.http.AiRequestBody;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiShapeRejection;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionHintSupport;
import gg.modl.backend.transcription.provider.TranscriptionProtocol;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.provider.TranscriptionResponseShape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class OpenAiTranscriptionClient implements TranscriptionClient {
    static final String PATH = "/audio/transcriptions";

    private final AiProviderCall call;
    private final TranscriptionShapeMemory shapes;

    public OpenAiTranscriptionClient(AiProviderCall call, TranscriptionShapeMemory shapes) {
        this.call = call;
        this.shapes = shapes;
    }

    @Override
    public TranscriptionProtocol protocol() {
        return TranscriptionProtocol.OPENAI_TRANSCRIPTIONS;
    }

    @Override
    public TranscriptSegments transcribe(TranscriptionConnection connection, TranscriptionRequest request, AiDeadline deadline)
        throws AiCallFailedException {
        TranscriptionResponseShape shape = shapes.shapeFor(connection);
        try {
            return send(connection, request, deadline, shape);
        } catch (AiCallFailedException failure) {
            if (shape != TranscriptionResponseShape.VERBOSE_JSON_SEGMENTS || failure.failure().rejection() != AiShapeRejection.OUTPUT_FORMAT
                || deadline.expired()) {
                throw failure;
            }
            TranscriptSegments plain = send(connection, request, deadline, TranscriptionResponseShape.JSON_TEXT);
            shapes.remember(connection, TranscriptionResponseShape.JSON_TEXT);
            return plain;
        }
    }

    private TranscriptSegments send(TranscriptionConnection connection, TranscriptionRequest request, AiDeadline deadline,
                                    TranscriptionResponseShape shape) throws AiCallFailedException {
        AiHttpRequest http = AiHttpRequest.post(AiProviderCall.resolve(connection.baseUrl(), PATH), headers(connection),
            new AiRequestBody.MultipartBody(parts(connection, request, shape)), AiHttpRequest.COMPLETION_LIMIT);
        return parse(call.completion(http, deadline), request.audio().durationMs());
    }

    static List<AiRequestBody.Part> parts(TranscriptionConnection connection, TranscriptionRequest request,
                                          TranscriptionResponseShape shape) {
        TranscriptionProviderDefinition provider = connection.provider();
        TranscriptionAudio audio = request.audio();
        List<AiRequestBody.Part> parts = new ArrayList<>();
        parts.add(new AiRequestBody.FilePart("file", audio.fileName(), audio.contentType(), audio.content()));
        parts.add(new AiRequestBody.TextPart("model", connection.model() == null ? "" : connection.model()));
        parts.add(new AiRequestBody.TextPart("temperature", "0"));
        switch (shape) {
            case VERBOSE_JSON_SEGMENTS -> {
                parts.add(new AiRequestBody.TextPart("response_format", "verbose_json"));
                parts.add(new AiRequestBody.TextPart("timestamp_granularities[]", "segment"));
                language(connection).ifPresent(parts::add);
            }
            case JSON_SEGMENTS -> {
                parts.add(new AiRequestBody.TextPart("response_format", "json"));
                parts.add(new AiRequestBody.TextPart("timestamp_granularities", "segment"));
            }
            case JSON_TEXT -> {
                parts.add(new AiRequestBody.TextPart("response_format", "json"));
                language(connection).ifPresent(parts::add);
            }
            case DEEPGRAM_UTTERANCES, GEMINI_JSON ->
                throw new IllegalArgumentException(shape + " is not a response of an OpenAI-compatible transcription");
        }
        if (!request.hints().isEmpty() && provider.hintSupport() == TranscriptionHintSupport.PROMPT_224_TOKENS) {
            parts.add(new AiRequestBody.TextPart("prompt", TranscriptionHintText.prompt(request.hints())));
        }
        return parts;
    }

    private static Optional<AiRequestBody.Part> language(TranscriptionConnection connection) {
        return connection.languages().size() == 1
            ? Optional.of(new AiRequestBody.TextPart("language", connection.languages().getFirst()))
            : Optional.empty();
    }

    static TranscriptSegments parse(JsonNode body, long durationMs) throws AiCallFailedException {
        JsonNode segments = body.path("segments");
        if (!body.path("text").isString() && !segments.isArray()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
        TranscriptBuilder transcript = new TranscriptBuilder(durationMs);
        if (segments.isArray()) {
            for (JsonNode segment : segments.values()) {
                transcript.add(TranscriptBuilder.seconds(segment.path("start")), TranscriptBuilder.seconds(segment.path("end")),
                    AiJson.text(segment, "text"), TranscriptSegments.Scores.whisper(
                        TranscriptBuilder.optionalNumber(segment.path("no_speech_prob")),
                        TranscriptBuilder.optionalNumber(segment.path("avg_logprob"))));
            }
        }
        if (transcript.empty()) {
            transcript.whole(AiJson.text(body, "text"));
        }
        return transcript.build(AiJson.text(body, "language"));
    }

    private static Map<String, String> headers(TranscriptionConnection connection) {
        Map<String, String> headers = new HashMap<>();
        connection.key().ifPresent(key -> headers.put("Authorization", "Bearer " + key));
        return headers;
    }
}
