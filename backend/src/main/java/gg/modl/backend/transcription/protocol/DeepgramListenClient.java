package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.http.AiRequestBody;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionHintSupport;
import gg.modl.backend.transcription.provider.TranscriptionProtocol;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class DeepgramListenClient implements TranscriptionClient {
    static final int MAX_KEYTERMS = 50;
    private static final List<String> KEYTERM_MODELS = List.of("nova-3", "flux");

    private final AiProviderCall call;

    public DeepgramListenClient(AiProviderCall call) {
        this.call = call;
    }

    @Override
    public TranscriptionProtocol protocol() {
        return TranscriptionProtocol.DEEPGRAM_LISTEN;
    }

    @Override
    public TranscriptSegments transcribe(TranscriptionConnection connection, TranscriptionRequest request, AiDeadline deadline)
        throws AiCallFailedException {
        Map<String, String> headers = new HashMap<>();
        connection.key().ifPresent(key -> headers.put("Authorization", "Token " + key));
        AiHttpRequest http = AiHttpRequest.post(AiProviderCall.resolve(connection.baseUrl(), "/listen?" + query(connection, request)),
            headers, new AiRequestBody.BinaryBody(request.audio().contentType(), request.audio().content()),
            AiHttpRequest.COMPLETION_LIMIT);
        return parse(call.completion(http, deadline), request.audio().durationMs());
    }

    static String query(TranscriptionConnection connection, TranscriptionRequest request) {
        StringJoiner query = new StringJoiner("&");
        if (connection.model() != null) {
            query.add("model=" + encode(connection.model()));
        }
        query.add("utterances=true").add("punctuate=true").add("profanity_filter=false").add("mip_opt_out=true");
        if (connection.languages().size() == 1) {
            query.add("language=" + encode(connection.languages().getFirst()));
        } else {
            query.add("detect_language=true");
        }
        if (connection.provider().hintSupport() == TranscriptionHintSupport.KEYTERM && takesKeyterms(connection.model())) {
            TranscriptionHintText.limited(request.hints(), MAX_KEYTERMS).forEach(term -> query.add("keyterm=" + encode(term)));
        }
        return query.toString();
    }

    private static boolean takesKeyterms(@Nullable String model) {
        return model != null && KEYTERM_MODELS.stream().anyMatch(model::startsWith);
    }

    static TranscriptSegments parse(JsonNode body, long durationMs) throws AiCallFailedException {
        JsonNode results = body.path("results");
        if (!results.isObject()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
        TranscriptBuilder transcript = new TranscriptBuilder(durationMs);
        JsonNode utterances = results.path("utterances");
        if (utterances.isArray()) {
            for (JsonNode utterance : utterances.values()) {
                transcript.add(TranscriptBuilder.seconds(utterance.path("start")), TranscriptBuilder.seconds(utterance.path("end")),
                    AiJson.text(utterance, "transcript"),
                    TranscriptSegments.Scores.confidence(TranscriptBuilder.optionalNumber(utterance.path("confidence"))));
            }
        }
        JsonNode channel = results.path("channels").path(0);
        if (transcript.empty()) {
            transcript.whole(AiJson.text(channel.path("alternatives").path(0), "transcript"));
        }
        return transcript.build(AiJson.text(channel, "detected_language"));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
