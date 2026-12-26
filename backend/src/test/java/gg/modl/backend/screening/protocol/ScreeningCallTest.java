package gg.modl.backend.screening.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

class ScreeningCallTest {
    private static final ScreeningConnection GUARD = new ScreeningConnection(ScreeningKind.GUARD_MODEL,
        URI.create("http://127.0.0.1:11434/v1"), null, "guard");
    private static final ScreeningConnection MODERATION = new ScreeningConnection(ScreeningKind.MODERATION_API,
        URI.create("https://api.example.com/v1"), "key", "omni-moderation-latest");
    private static final List<String> CATEGORIES = ScreeningCatalog.categories(ScreeningKind.GUARD_MODEL);

    private final AiProviderCall provider = mock(AiProviderCall.class);
    private final ScreeningCall call = new ScreeningCall(provider);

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
