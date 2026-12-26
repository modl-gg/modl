package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentLoreTest {
    private static final String NOTICE = "more in the panel";

    private final MapLocaleManager locale = new MapLocaleManager().put("menus.common.content_cut", NOTICE);

    @Test
    void contentLinesCarryOnlyThePlayerText() {
        assertEquals(Arrays.asList("Reason: Chat Abuse", "", "one two three four five six seven", "eight"),
                lore("**Reason:** Chat Abuse\n\none two three four five six seven eight\n"));
    }

    @Test
    void theMarkdownOfThePanelIsTakenOut() {
        assertEquals(Arrays.asList("Title", "quoted", "bold code link struck", "", "x = 1"),
                lore("## Title\n> quoted\n**bold** `code` [link](https://example.com/a) ~~struck~~\n```\nx = 1\n```\n")
                        .subList(0, 5));
    }

    @Test
    void nothingIsShownForMissingContent() {
        assertEquals(Collections.emptyList(), lore(null));
        assertEquals(Collections.emptyList(), lore(""));
    }

    @Test
    void fifteenLinesFitWithoutTheNotice() {
        List<String> lore = lore(lines(ContentLore.MAX_LINES));

        assertEquals(ContentLore.MAX_LINES, lore.size());
        assertEquals("x", lore.get(ContentLore.MAX_LINES - 1));
    }

    @Test
    void moreLinesEndWithTheNotice() {
        List<String> lore = lore(lines(5_000));

        assertEquals(ContentLore.MAX_LINES + 1, lore.size());
        assertEquals(NOTICE, lore.get(ContentLore.MAX_LINES));
    }

    @Test
    void aWordWithoutSpacesIsBrokenAndCut() {
        List<String> lore = lore(String.join("", Collections.nCopies(10_000, "w")));

        assertEquals(ContentLore.MAX_LINES + 1, lore.size());
        assertEquals(ContentLore.MAX_LINE_CODE_POINTS, lore.get(0).length());
        assertEquals(NOTICE, lore.get(ContentLore.MAX_LINES));
    }

    @Test
    void aBrokenWordKeepsItsSurrogatePairsTogether() {
        String emoji = new String(Character.toChars(0x1F600));

        List<String> lore = lore("a" + String.join("", Collections.nCopies(60, emoji)));

        assertEquals(2, lore.size());
        assertEquals("a" + String.join("", Collections.nCopies(39, emoji)), lore.get(0));
        assertEquals(String.join("", Collections.nCopies(21, emoji)), lore.get(1));
    }

    @Test
    void aLineHoldsAtMostFortyCharacters() {
        List<String> lore = lore("internationalization misunderstanding notwithstanding");

        assertEquals(Arrays.asList("internationalization misunderstanding", "notwithstanding"), lore);
        assertTrue(lore.stream().allMatch(line -> line.length() <= ContentLore.MAX_LINE_CODE_POINTS));
    }

    @Test
    void markupInTheTextStaysText() {
        assertEquals(Collections.singletonList("<red>hi &cthere"), lore("<red>hi &cthere"));
    }

    private static String lines(int count) {
        return String.join("\n", Collections.nCopies(count, "x"));
    }

    private List<String> lore(String content) {
        return ContentLore.of(content, locale).stream().map(ChatText::plainText).collect(Collectors.toList());
    }
}
