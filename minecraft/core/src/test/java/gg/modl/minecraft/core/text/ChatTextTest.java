package gg.modl.minecraft.core.text;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatTextTest {

    @Test
    void aDottedWordIsNotALink() {
        ChatText text = ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true.");

        assertEquals("Set command_sources.command_blocks in config.yml to true.", text.plainText());
        assertTrue(text.runs().stream().allMatch(run -> run.link() == null), text.runs().toString());
    }

    @Test
    void aBareDomainIsNotALink() {
        assertNoLinks(ChatText.fromLegacy("Visit modl.gg or www.example.com for help"));
    }

    @Test
    void anAddressWithASchemeIsALinkOnlyOverTheAddress() {
        ChatText text = ChatText.fromLegacy("&7Is this an error? Appeal at https://panel.example.com/appeal using ID #AB12.");

        assertEquals(Arrays.asList("Is this an error? Appeal at ", "https://panel.example.com/appeal", " using ID #AB12."),
                texts(text));
        assertEquals("https://panel.example.com/appeal", text.runs().get(1).link());
        assertNull(text.runs().get(0).link());
        assertNull(text.runs().get(2).link());
        assertEquals(RunColor.of(NamedColor.GRAY), text.runs().get(1).style().color());
    }

    @Test
    void trailingSentencePunctuationStaysOutOfTheLink() {
        ChatText text = ChatText.fromLegacy("Open http://localhost:8080/panel.");

        assertEquals("http://localhost:8080/panel", text.runs().get(1).link());
        assertEquals(".", text.runs().get(2).text());
    }

    @Test
    void aSchemeInsideAWordIsNotALink() {
        assertNoLinks(ChatText.fromLegacy("xhttps://example.com and 9https://example.com"));
    }

    @Test
    void anAddressInBracketsLinksWithoutTheBrackets() {
        ChatText text = ChatText.fromLegacy("(https://example.com)");

        assertEquals(Arrays.asList("(", "https://example.com", ")"), texts(text));
        assertEquals("https://example.com", text.runs().get(1).link());
    }

    @Test
    void anAddressBetweenWordsWithoutSpacesLinksOnlyTheAddress() {
        ChatText text = ChatText.fromLegacy("、https://x.example/aにて");

        assertEquals(Arrays.asList("、", "https://x.example/a", "にて"), texts(text));
        assertEquals("https://x.example/a", text.runs().get(1).link());
    }

    @Test
    void anErrorIsRed() {
        TextRun run = onlyRun(ChatText.error("Usage: /ban <player>"));

        assertEquals("Usage: /ban <player>", run.text());
        assertEquals(RunColor.of(NamedColor.RED), run.style().color());
    }

    @Test
    void anAddressWithoutAHostIsNotALink() {
        assertNoLinks(ChatText.fromLegacy("https:// is not an address"));
    }

    @Test
    void ampersandAndSectionCodesBothBecomeColors() {
        for (String legacy : new String[]{"&cBanned", "\u00a7cBanned", "\u00a7CBanned"}) {
            TextRun run = onlyRun(ChatText.fromLegacy(legacy));
            assertEquals("Banned", run.text(), legacy);
            assertEquals(RunColor.of(NamedColor.RED), run.style().color(), legacy);
        }
    }

    @Test
    void aColorCodeClearsEarlierDecorationsAndAResetClearsEverything() {
        ChatText text = ChatText.fromLegacy("&l&nLoud&cred&lbold&rplain");

        assertEquals(Arrays.asList("Loud", "red", "bold", "plain"), texts(text));
        assertTrue(text.runs().get(0).style().has(Decoration.BOLD));
        assertTrue(text.runs().get(0).style().has(Decoration.UNDERLINED));
        assertEquals(Collections.emptySet(), text.runs().get(1).style().decorations());
        assertTrue(text.runs().get(2).style().has(Decoration.BOLD));
        assertEquals(RunColor.of(NamedColor.RED), text.runs().get(2).style().color());
        assertEquals(TextStyle.PLAIN, text.runs().get(3).style());
    }

    @Test
    void theHexColorThatMiniMessageTagsRenderToIsKept() {
        TextRun run = onlyRun(ChatText.fromLegacy("\u00a7x\u00a7f\u00a7f\u00a78\u00a78\u00a70\u00a70Notice"));

        assertEquals("Notice", run.text());
        assertEquals(RunColor.rgb(0xFF8800), run.style().color());
        assertEquals(NamedColor.GOLD, RunColor.rgb(0xFF8800).nearestNamed());
    }

    @Test
    void pairsThatAreNotCodesStayLiteral() {
        for (String legacy : new String[]{"Tom & Jerry", "&z marks the spot", "&x&#ff0000", "Salt &pepper", "50\u00a7"}) {
            ChatText text = ChatText.fromLegacy(legacy);
            assertEquals(legacy, text.plainText(), legacy);
            assertNull(onlyRun(text).style().color(), legacy);
        }
    }

    @Test
    void linesSplitAtLineBreaksAndKeepTheirStyle() {
        List<ChatText> lines = ChatText.fromLegacy("&cfirst\nsecond\n\n").lines();

        assertEquals(Arrays.asList("first", "second", "", ""),
                lines.stream().map(ChatText::plainText).collect(Collectors.toList()));
        assertEquals(RunColor.of(NamedColor.RED), onlyRun(lines.get(1)).style().color());
        assertTrue(lines.get(2).isEmpty());
    }

    @Test
    void legacyTextWritesTheStylesBackAsSectionCodes() {
        String legacy = "plain \u00a7cred \u00a7lbold\u00a7r back \u00a7x\u00a7f\u00a7f\u00a78\u00a78\u00a70\u00a70hex";

        assertEquals(legacy, ChatText.fromLegacy(legacy).legacyText());
    }

    private static void assertNoLinks(ChatText text) {
        assertTrue(text.runs().stream().allMatch(run -> run.link() == null), text.runs().toString());
    }

    private static List<String> texts(ChatText text) {
        return text.runs().stream().map(TextRun::text).collect(Collectors.toList());
    }

    private static TextRun onlyRun(ChatText text) {
        assertEquals(1, text.runs().size(), text.runs().toString());
        return text.runs().get(0);
    }
}
