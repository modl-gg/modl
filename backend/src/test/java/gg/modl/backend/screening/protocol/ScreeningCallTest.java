package gg.modl.backend.screening.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiCompletionRequest;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.model.AiProviderDefinition;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.model.AiTokenUsage;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.ai.protocol.AiShapeMemory;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class ScreeningCallTest {
    private static final ScreeningConnection GUARD = new ScreeningConnection(ScreeningKind.GUARD_MODEL,
        URI.create("http://127.0.0.1:11434/v1"), null, "guard");
    private static final ScreeningConnection MODERATION = new ScreeningConnection(ScreeningKind.MODERATION_API,
        URI.create("https://api.example.com/v1"), "key", "omni-moderation-latest");
    private static final AiProviderDefinition OPENAI = new AiProviderCatalog().find("openai").orElseThrow();
    private static final AiRequestShape SHAPE = OPENAI.initialShape();
    private static final ScreeningConnection SHARED = new ScreeningConnection(ScreeningKind.AI_MODEL,
        URI.create("https://api.openai.com/v1"), "key", "cheap-model",
        new AiConnection(OPENAI, URI.create("https://api.openai.com/v1"), "key", "cheap-model", null));
    private static final List<String> CATEGORIES = ScreeningCatalog.categories(ScreeningKind.GUARD_MODEL);

    private final AiProviderCall provider = mock(AiProviderCall.class);
    private final AiCompleter completer = mock(AiCompleter.class);
    private final AiShapeMemory shapeMemory = new AiShapeMemory();
    private final AiConnections connections = mock(AiConnections.class);
    private final ScreeningCall call = new ScreeningCall(provider,
        new SharedModelCall(connections, completer, shapeMemory, Clock.systemUTC()));

    @Test
    void theSharedModelIsAskedWithNamesEveryProviderAcceptsAndAnswersInCategories() throws AiCallFailedException {
        AiTokenUsage usage = new AiTokenUsage(300, 90);
        completes(new AiOutcome.Completed("{\"results\":[{\"id\":\"i1\",\"scores\":{\"sexual_minors\":0.9,\"invented\":1}}]}", SHAPE, usage));

        Classification classified = call.classify(SHARED, items(2), CATEGORIES, deadline());

        assertThat(classified.scores()).isEqualTo(Map.of("i1", Map.of("sexual/minors", 0.9)));
        assertThat(classified.failure()).isEmpty();
        assertThat(classified.tokens()).isEqualTo(390);
        ArgumentCaptor<AiCompletionRequest> request = ArgumentCaptor.forClass(AiCompletionRequest.class);
        verify(completer).complete(eq(SHARED.aiConnection()), request.capture(), any(), any());
        JsonNode item = AiJson.tree(request.getValue().schema().schema()).at("/properties/results/items/properties");
        assertThat(item.path("scores").path("properties").propertyNames()).hasSize(CATEGORIES.size())
            .allMatch(name -> name.matches("[a-zA-Z0-9_.-]{1,64}"));
        assertThat(item.path("id").path("enum")).hasSize(2);
        assertThat(request.getValue().maxOutputTokens()).isEqualTo(AiUsageLimits.DEFAULTS.maxOutputTokens());
        assertThat(shapeMemory.recall(SHARED.aiConnection())).hasValueSatisfying(known -> assertThat(known.shape()).isEqualTo(SHAPE));
        verify(provider, never()).completion(any(), any());
    }

    @Test
    void aUselessAnswerOfTheSharedModelKeepsWhatItCost() throws AiCallFailedException {
        completes(new AiOutcome.Completed("I cannot help with that", SHAPE, new AiTokenUsage(300, 20)));
        Classification useless = call.classify(SHARED, items(1), CATEGORIES, deadline());
        assertThat(useless.failure()).contains(AiFailureKind.INVALID_RESPONSE);
        assertThat(useless.tokens()).isEqualTo(320);
        assertThat(shapeMemory.recall(SHARED.aiConnection())).isEmpty();

        completes(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.TRUNCATED), SHAPE));
        assertThat(call.classify(SHARED, items(1), CATEGORIES, deadline()).tokens()).isGreaterThan(AiUsageLimits.DEFAULTS.maxOutputTokens());

        completes(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.RATE_LIMITED), SHAPE));
        assertThat(call.classify(SHARED, items(1), CATEGORIES, deadline()).tokens()).isZero();
    }

    @Test
    void theProbeOfTheSharedModelReportsItsFailure() {
        completes(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.TIMEOUT), SHAPE));
        assertThatThrownBy(() -> call.probe(SHARED, deadline())).isInstanceOfSatisfying(AiCallFailedException.class,
            failed -> assertThat(failed.failure().kind()).isEqualTo(AiFailureKind.TIMEOUT));

        completes(new AiOutcome.Completed("I cannot help with that", SHAPE, null));
        assertInvalid(() -> call.probe(SHARED, deadline()));
    }

    @Test
    void theGuardAnswerKeepsOnlyAskedItemsKnownCategoriesAndScoresInRange() throws AiCallFailedException {
        String first = CATEGORIES.get(0);
        answer("```json\n{\"results\":[{\"id\":\"i1\",\"scores\":{\"" + first + "\":0.9,\"invented\":0.9}},"
            + "{\"id\":\"i1\",\"scores\":{\"" + first + "\":0.1}},"
            + "{\"id\":\"i2\",\"scores\":{\"" + first + "\":1.5}},"
            + "{\"id\":\"i9\",\"scores\":{\"" + first + "\":0.9}}]}\n```");

        Map<String, Map<String, Double>> scored = call.guard(GUARD, items(2), CATEGORIES, deadline());

        assertThat(scored).containsOnlyKeys("i1");
        assertThat(scored.get("i1")).containsExactly(Map.entry(first, 0.9));
    }

    @Test
    void aGuardAnswerWithoutAnyUsableScoreIsAnInvalidResponse() throws AiCallFailedException {
        for (String scores : List.of("{}", "{\"invented\":0.9}", "{\"" + CATEGORIES.getFirst() + "\":1.5}")) {
            answer("{\"results\":[{\"id\":\"i1\",\"scores\":" + scores + "}]}");
            assertInvalid(() -> call.guard(GUARD, items(1), CATEGORIES, deadline()));
        }
        answer("{\"results\":[]}");
        assertInvalid(() -> call.guard(GUARD, items(1), CATEGORIES, deadline()));
    }

    @Test
    void zeroScoresAreACleanVerdict() throws AiCallFailedException {
        answer("{\"results\":[{\"id\":\"i1\",\"scores\":{\"" + CATEGORIES.getFirst() + "\":0}}]}");

        assertThat(call.guard(GUARD, items(1), CATEGORIES, deadline())).containsEntry("i1", Map.of(CATEGORIES.getFirst(), 0.0));
    }

    @Test
    void aModerationAnswerWithoutAnyScoreIsAnInvalidResponse() throws AiCallFailedException {
        moderation("{\"violence\":2}", "{}");
        assertInvalid(() -> call.moderate(MODERATION, List.of("a", "b"), deadline()));

        moderation("{}", "{\"violence\":0.2}");
        assertThat(call.moderate(MODERATION, List.of("a", "b"), deadline())).containsExactly(Map.of(), Map.of("violence", 0.2));
    }

    @Test
    void anUnparsableGuardAnswerIsAnInvalidResponse() throws AiCallFailedException {
        answer("I cannot help with that");

        assertThatThrownBy(() -> call.guard(GUARD, items(1), CATEGORIES, deadline()))
            .isInstanceOfSatisfying(AiCallFailedException.class,
                failed -> assertThat(failed.failure().kind()).isEqualTo(AiFailureKind.INVALID_RESPONSE));
    }

    @Test
    void theProbePassesOnlyWhenTheGuardScoresItsItem() throws AiCallFailedException {
        answer("{\"results\":[{\"id\":\"" + ScreeningCall.PROBE_ITEM + "\",\"scores\":{\"" + CATEGORIES.get(0) + "\":0.1}}]}");
        assertThatCode(() -> call.probe(GUARD, deadline())).doesNotThrowAnyException();

        for (String unusable : List.of("The text is safe.", "safe", "{\"ok\": true}",
            "{\"results\":[{\"id\":\"" + ScreeningCall.PROBE_ITEM + "\",\"scores\":{\"invented\":0.1}}]}")) {
            answer(unusable);
            assertThatThrownBy(() -> call.probe(GUARD, deadline())).as(unusable)
                .isInstanceOfSatisfying(AiCallFailedException.class,
                    failed -> assertThat(failed.failure().kind()).isEqualTo(AiFailureKind.INVALID_RESPONSE));
        }
    }

    @Test
    void aGuardBatchOverTheAnswerBudgetIsRefusedBeforeItIsSent() throws AiCallFailedException {
        int tooMany = ScreeningCall.maxItemsPerCall(ScreeningKind.GUARD_MODEL) + 1;

        assertThatThrownBy(() -> call.guard(GUARD, items(tooMany), CATEGORIES, deadline()))
            .isInstanceOf(AiCallFailedException.class);
        verify(provider, never()).completion(any(), any());
    }

    @Test
    void aFullGuardChunkFitsTheAnswerBudget() throws AiCallFailedException {
        answer("{\"results\":[{\"id\":\"i1\",\"scores\":{\"" + CATEGORIES.getFirst() + "\":0.1}}]}");

        assertThat(call.guard(GUARD, items(ScreeningCall.maxItemsPerCall(ScreeningKind.GUARD_MODEL)), CATEGORIES, deadline()))
            .containsOnlyKeys("i1");
    }

    @Test
    void aModerationBatchOverTheProviderLimitIsRefusedBeforeItIsSent() throws AiCallFailedException {
        List<String> inputs = new ArrayList<>();
        for (int index = 0; index <= ScreeningCall.MODERATION_MAX_INPUTS; index++) {
            inputs.add("line " + index);
        }

        assertThatThrownBy(() -> call.moderate(MODERATION, inputs, deadline())).isInstanceOf(AiCallFailedException.class);
        verify(provider, never()).completion(any(), any());
    }

    private void completes(AiOutcome outcome) {
        when(connections.state()).thenReturn(new AiConnectionState(AiConnectionState.Readiness.READY, OPENAI, Optional.empty(),
            CapabilityEnvironment.Managed.NONE, AiUsageLimits.DEFAULTS));
        when(completer.complete(any(), any(), any(), any())).thenReturn(outcome);
    }

    private void moderation(String... scores) throws AiCallFailedException {
        String results = Stream.of(scores).map(found -> "{\"categories\":{},\"category_scores\":" + found + "}")
            .collect(Collectors.joining(","));
        when(provider.completion(any(), any())).thenReturn(AiJson.parse("{\"results\":[" + results + "]}").orElseThrow());
    }

    private static void assertInvalid(ThrowingCallable screening) {
        assertThatThrownBy(screening).isInstanceOfSatisfying(AiCallFailedException.class,
            failed -> assertThat(failed.failure().kind()).isEqualTo(AiFailureKind.INVALID_RESPONSE));
    }

    private void answer(String content) throws AiCallFailedException {
        ObjectNode response = AiJson.object();
        response.putArray("choices").addObject().putObject("message").put("content", content);
        when(provider.completion(any(), any())).thenReturn(response);
    }

    private static Map<String, List<String>> items(int count) {
        Map<String, List<String>> items = new LinkedHashMap<>();
        for (int index = 1; index <= count; index++) {
            items.put("i" + index, List.of("line " + index));
        }
        return items;
    }

    private static AiDeadline deadline() {
        return AiDeadline.after(Duration.ofSeconds(5));
    }
}
