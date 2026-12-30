package gg.modl.backend.screening.protocol;

import gg.modl.backend.ai.model.AiAttemptGate;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiCompletionRequest;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.model.AiTokenUsage;
import gg.modl.backend.ai.protocol.AiShapeMemory;
import java.time.Clock;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class SharedModelCall {
    private final AiConnections connections;
    private final AiCompleter completer;
    private final AiShapeMemory shapeMemory;
    private final Clock clock;

    public SharedModelCall(AiConnections connections, AiCompleter completer, AiShapeMemory shapeMemory, Clock clock) {
        this.connections = connections;
        this.completer = completer;
        this.shapeMemory = shapeMemory;
        this.clock = clock;
    }

    Classification classify(AiConnection connection, ScreeningPrompt prompt, AiDeadline deadline) {
        int maxOutputTokens = Math.max(prompt.answerTokens(), connections.state().limits().maxOutputTokens());
        AiCompletionRequest request = new AiCompletionRequest(prompt.system(), prompt.user(), prompt.schema(), maxOutputTokens);
        AiOutcome outcome = completer.complete(connection, request, deadline, AiAttemptGate.UNMETERED);
        AiTokenUsage spent = outcome.spent(prompt.estimatedTokens(), maxOutputTokens);
        return switch (outcome) {
            case AiOutcome.Failed failed -> Classification.failed(failed.failure().kind(), spent);
            case AiOutcome.Completed completed -> {
                Map<String, Map<String, Double>> scores = prompt.scores(completed.text());
                if (scores.isEmpty()) {
                    yield Classification.failed(AiFailureKind.INVALID_RESPONSE, spent);
                }
                shapeMemory.remember(connection, completed.shape(), clock.instant());
                yield new Classification(scores, null, spent);
            }
        };
    }
}
