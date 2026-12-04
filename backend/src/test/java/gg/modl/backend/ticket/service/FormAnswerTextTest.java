package gg.modl.backend.ticket.service;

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
