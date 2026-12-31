package gg.modl.backend.ticket.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FormAnswerTextTest {

    @Test
    void chosenOptionsAreListedAsText() {
        assertThat(FormAnswerText.of(List.of("Lag"))).isEqualTo("Lag");
        assertThat(FormAnswerText.of(List.of("Lag", "Ping", "Other"))).isEqualTo("Lag, Ping, Other");
        assertThat(FormAnswerText.of(Arrays.asList(" Lag ", null, "", "Ping"))).isEqualTo("Lag, Ping");
        assertThat(FormAnswerText.of(List.of())).isEmpty();
    }

    @Test
    void singleAnswersKeepTheirText() {
        assertThat(FormAnswerText.of("I was lagging")).isEqualTo("I was lagging");
        assertThat(FormAnswerText.of(true)).isEqualTo("true");
        assertThat(FormAnswerText.of(null)).isEmpty();
    }

    @Test
    void onlyTextNumbersBooleansAndFlatListsArePlain() {
        for (Object plain : List.of("text", 4.5, true, List.of(), List.of("a", 1, false))) {
            assertThat(FormAnswerText.isPlain(plain)).as(plain.toString()).isTrue();
        }
        for (Object nested : List.of(Map.of(), Map.of("a", "b"), List.of(Map.of("url", "x")), List.of(List.of("a")))) {
            assertThat(FormAnswerText.isPlain(nested)).as(nested.toString()).isFalse();
        }
        assertThat(FormAnswerText.isPlain(null)).isTrue();
    }

    @Test
    void theAnswerContentShowsChosenOptionsWithoutListSyntaxAndSkipsEmptyChoices() {
        TicketContentService content = new TicketContentService(mock(StoredObjectUrlResolver.class));
        Map<String, Object> answers = new LinkedHashMap<>();
        answers.put("reason", "I was lagging");
        answers.put("causes", List.of("Lag", "Ping"));
        answers.put("nothingChosen", List.of());

        String body = content.buildFormDataContent(answers, Map.of("reason", "Why should this be amended", "causes", "Cause"));

        assertThat(body).isEqualTo("**Why should this be amended:** I was lagging\n\n**Cause:** Lag, Ping");
    }
}
