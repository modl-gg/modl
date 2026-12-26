package gg.modl.backend.livemoderation.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServerChatWindowTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
    private static final Duration CONTEXT = Duration.ofMinutes(2);

    private final ServerChatWindow window = new ServerChatWindow();
    private long nextId = 1;

    @Test
    void theContextKeepsTheSubjectsLinesTheLinesBeforeThemAndLinesThatNameTheSubject() {
        for (int filler = 0; filler < 8; filler++) {
            say("bystander", "Bystander", "filler " + filler);
        }
        say("p1", "Steve", "you are all terrible");
        say("p2", "Alex", "calm down Steve");
        say("p3", "Notch", "unrelated");

        List<String> context = texts(window.contextFor("lobby", "p1", "Steve", START.plusSeconds(60), 20, CONTEXT));

        assertThat(context).containsExactly("filler 3", "filler 4", "filler 5", "filler 6", "filler 7", "you are all terrible",
            "calm down Steve");
    }

    @Test
    void linesByPlayersTheSubjectNamedAreKept() {
        say("p2", "Alex", "hello");
        say("p1", "Steve", "shut up alex");
        for (int filler = 0; filler < 6; filler++) {
            say("bystander", "Bystander", "filler " + filler);
        }
        say("p2", "Alex", "rude");

        assertThat(texts(window.contextFor("lobby", "p1", "Steve", START.plusSeconds(60), 20, CONTEXT))).contains("rude");
    }

    @Test
    void namesMatchOnlyAsWholeWords() {
        say("p1", "Al", "bye everyone, see you jeb");
        for (int filler = 0; filler < 6; filler++) {
            say("bystander", "Bystander", "filler " + filler);
        }
        say("p2", "Notch", "the gallery is open");
        say("p3", "Ev", "hi");
        say("p4", "Jeb", "thanks Al.");

        assertThat(texts(window.contextFor("lobby", "p1", "Al", START.plusSeconds(60), 20, CONTEXT)))
            .contains("thanks Al.")
            .doesNotContain("the gallery is open", "hi");
    }

    @Test
    void theContextIsCappedToTheNewestLinesAndOtherServersAreIgnored() {
        for (int line = 0; line < 10; line++) {
            say("p1", "Steve", "line " + line);
        }
        window.append("survival", new WindowLine(nextId++, "p1", "Steve", "elsewhere", START), START);

        assertThat(texts(window.contextFor("lobby", "p1", "Steve", START.plusSeconds(60), 3, CONTEXT)))
            .containsExactly("line 7", "line 8", "line 9");
        assertThat(window.contextFor("hub", "p1", "Steve", START, 3, CONTEXT)).isEmpty();
    }

    @Test
    void theWindowHoldsABoundedNumberOfLinesPerServer() {
        for (int line = 0; line < ServerChatWindow.LINES_PER_SERVER + 50; line++) {
            say("p1", "Steve", "line " + line);
        }

        assertThat(window.contextFor("lobby", "p1", "Steve", START.plusSeconds(10_000), 1_000, Duration.ofHours(10)))
            .hasSize(ServerChatWindow.LINES_PER_SERVER);
    }

    @Test
    void aNewServerReplacesTheOneThatWasQuietTheLongest() {
        say("p1", "Steve", "hello");
        for (int server = 0; server < ServerChatWindow.MAX_SERVERS; server++) {
            window.append("server-" + server, new WindowLine(nextId++, "p1", "Steve", "hi", START), START);
        }

        assertThat(window.contextFor("lobby", "p1", "Steve", START.plusSeconds(60), 20, CONTEXT)).isEmpty();
        assertThat(window.contextFor("server-255", "p1", "Steve", START.plusSeconds(60), 20, CONTEXT)).hasSize(1);
    }

    @Test
    void aServerWhoseClockIsWrongStillGivesItsContext() {
        Instant now = START.plusSeconds(60);
        window.append("lobby", new WindowLine(1, "p2", "Alex", "from the past", now.minus(Duration.ofMinutes(5))), now);
        window.append("lobby", new WindowLine(2, "p1", "Steve", "from the future", now.plus(Duration.ofMinutes(2))), now);

        assertThat(texts(window.contextFor("lobby", "p1", "Steve", now, 20, CONTEXT))).containsExactly("from the past", "from the future");
        assertThat(window.contextFor("lobby", "p1", "Steve", now.plus(Duration.ofMinutes(3)), 20, CONTEXT)).isEmpty();
    }

    @Test
    void evidenceKeepsTheStartOfAnOverlongLine() {
        WindowLine line = new WindowLine(1, "p1", "Steve", "a".repeat(WindowLine.MAX_EVIDENCE_CODE_POINTS + 10), START);

        assertThat(line.evidenceText()).isEqualTo("a".repeat(WindowLine.MAX_EVIDENCE_CODE_POINTS));
    }

    private void say(String playerId, String name, String text) {
        long id = nextId++;
        Instant now = START.plusSeconds(id);
        window.append("lobby", new WindowLine(id, playerId, name, text, now), now);
    }

    private static List<String> texts(List<WindowLine> lines) {
        return lines.stream().map(WindowLine::text).toList();
    }
}
