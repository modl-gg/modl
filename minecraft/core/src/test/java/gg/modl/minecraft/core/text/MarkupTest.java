package gg.modl.minecraft.core.text;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkupTest {

    @Test
    void ampersandCodesRenderLikeLegacyText() {
        assertEquals("\u00a7cDenied \u00a7lnow", ChatText.fromMarkup("&cDenied &lnow").legacyText());
    }

    @Test
    void pairsThatAreNotCodesStayLiteral() {
        assertEquals("Tom & Jerry &z &x", ChatText.fromMarkup("Tom & Jerry &z &x").legacyText());
    }

    @Test
    void miniMessageColorsAndDecorationsBecomeStyles() {
        assertEquals("\u00a7cDenied \u00a7lnow\u00a7r", ChatText.fromMarkup("<red>Denied <bold>now</bold></red>").legacyText());
    }

    @Test
    void placeholderLikeWordsStayLiteral() {
        String usage = "Run /modl import <source> confirm <widen|skip> or /modl link <code>. a < b and c > d";

        assertEquals(usage, ChatText.fromMarkup(usage).plainText());
    }

    @Test
    void shortTagsLineBreaksAndUnrenderedTagsAreHandled() {
        assertEquals("\u00a7lbold\u00a7r \u00a7oit\u00a7r\nnext rainbow",
                ChatText.fromMarkup("<b>bold</b> <i>it</i><br>next <rainbow>rainbow</rainbow>").legacyText());
    }

    @Test
    void unknownTagsWithArgumentsStayLiteral() {
        assertEquals("<value> and </value> <x:y>text</x:y>",
                ChatText.fromMarkup("<value> and </value> <x:y>text</x:y>").plainText());
    }

    @Test
    void colorTagsTakeNamedAndHexArguments() {
        List<TextRun> runs = ChatText.fromMarkup("<color:red>red</color><c:#123456>hex</c><#FF8800>gold").runs();

        assertEquals(RunColor.of(NamedColor.RED), runs.get(0).style().color());
        assertEquals(RunColor.rgb(0x123456), runs.get(1).style().color());
        assertEquals(RunColor.rgb(0xFF8800), runs.get(2).style().color());
    }

    @Test
    void aClosingTagReturnsToTheStyleBeforeItsOpeningTag() {
        List<TextRun> runs = ChatText.fromMarkup("<bold><red>a</red> b</bold> c").runs();

        assertEquals(RunColor.of(NamedColor.RED), runs.get(0).style().color());
        assertTrue(runs.get(0).style().has(Decoration.BOLD));
        assertNull(runs.get(1).style().color());
        assertTrue(runs.get(1).style().has(Decoration.BOLD));
        assertEquals(TextStyle.PLAIN, runs.get(2).style());
    }

    @Test
    void clickTagsCarryEveryAction() {
        ChatText text = ChatText.fromMarkup("<click:open_url:'https://example.com/a?b=1&c=2'>open</click>"
                + "<click:run_command:/help>run</click>"
                + "<click:suggest_command:\"/msg x\">suggest</click>"
                + "<click:copy_to_clipboard:'it\\'s'>copy</click>plain");

        assertEquals(TextClick.openUrl("https://example.com/a?b=1&c=2"), run(text, "open").click());
        assertEquals(TextClick.runCommand("/help"), run(text, "run").click());
        assertEquals(TextClick.suggestCommand("/msg x"), run(text, "suggest").click());
        assertEquals(TextClick.copyToClipboard("it's"), run(text, "copy").click());
        assertNull(run(text, "plain").click());
    }

    @Test
    void anUnquotedClickValueKeepsItsColons() {
        TextRun run = onlyRun(ChatText.fromMarkup("<click:open_url:https://example.com:8080/a>x</click>"));

        assertEquals(TextClick.openUrl("https://example.com:8080/a"), run.click());
    }

    @Test
    void hoverTextIsMarkupOfItsOwn() {
        TextRun run = run(ChatText.fromMarkup("<hover:show_text:'<red>Read <b>me</b>'>Hover</hover>"), "Hover");

        ChatText hover = run.hover();
        assertEquals("Read me", hover.plainText());
        assertEquals(RunColor.of(NamedColor.RED), hover.runs().get(0).style().color());
    }

    @Test
    void anExplicitClickIsNotReplacedByAWebLink() {
        TextRun run = onlyRun(ChatText.fromMarkup("<click:run_command:/help>https://example.com</click>"));

        assertEquals(TextClick.runCommand("/help"), run.click());
    }

    @Test
    void anUnknownClickActionIsIgnoredButItsTextStays() {
        TextRun run = onlyRun(ChatText.fromMarkup("<click:change_page:2>Next</click>"));

        assertEquals("Next", run.text());
        assertNull(run.click());
    }

    @Test
    void literalValuesNeverBecomeMarkup() {
        ChatText text = ChatText.fromMarkup("<click:run_command:'/target {player}'>Target {player}</click> {reason}",
                Collections.singletonMap("reason", "<click:run_command:'/op me'>&cfree</click>"));
        ChatText withPlayer = ChatText.fromMarkup("<click:run_command:'/target {player}'>{player}</click>",
                Collections.singletonMap("player", "Steve"));

        assertEquals(" <click:run_command:'/op me'>&cfree</click>", text.runs().get(1).text());
        assertNull(text.runs().get(1).click());
        assertEquals(TextClick.runCommand("/target Steve"), onlyRun(withPlayer).click());
        assertEquals("Steve", withPlayer.plainText());
    }

    @Test
    void aLiteralValueThatIsAnAddressIsLinked() {
        ChatText text = ChatText.fromMarkup("Open {url}", Collections.singletonMap("url", "https://example.com"));

        assertEquals(TextClick.openUrl("https://example.com"), run(text, "https://example.com").click());
    }

    @Test
    void aResetClearsTagsAndClicks() {
        List<TextRun> runs = ChatText.fromMarkup("<click:run_command:/a><red>a<reset>b").runs();

        assertEquals(TextStyle.PLAIN, runs.get(1).style());
        assertNull(runs.get(1).click());
        assertFalse(runs.get(0).style().equals(TextStyle.PLAIN));
    }

    private static TextRun run(ChatText text, String content) {
        List<TextRun> matches = text.runs().stream().filter(run -> run.text().equals(content)).collect(Collectors.toList());
        assertEquals(1, matches.size(), text.toString());
        return matches.get(0);
    }

    private static TextRun onlyRun(ChatText text) {
        assertEquals(1, text.runs().size(), text.toString());
        return text.runs().get(0);
    }
}
