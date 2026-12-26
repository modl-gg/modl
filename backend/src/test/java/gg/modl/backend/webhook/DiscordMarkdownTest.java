package gg.modl.backend.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DiscordMarkdownTest {
    @ParameterizedTest
    @CsvSource({
        "Dark_Knight_, Dark\\_Knight\\_",
        "**bold** ~~gone~~ ||spoiler||, \\*\\*bold\\*\\* \\~\\~gone\\~\\~ \\|\\|spoiler\\|\\|",
        "`code`, \\`code\\`",
        "<@&42> <t:0>, \\<@&42\\> \\<t:0\\>",
        "C:\\temp, C:\\\\temp",
        "a - b #1, a - b #1"
    })
    void markdownInAValueIsShownAsWritten(String value, String escaped) {
        assertThat(DiscordMarkdown.escape(value)).isEqualTo(escaped);
    }

    @Test
    void headingsListsAndQuotesAreEscapedOnlyWhereALineStarts() {
        assertThat(DiscordMarkdown.escape("# one\n  - two\n-# three\n> four\nfive # - six"))
            .isEqualTo("\\# one\n  \\- two\n\\-# three\n\\> four\nfive # - six");
    }

    @Test
    void aMaskedLinkBecomesText() {
        assertThat(DiscordMarkdown.escape("[Panel](https://evil.example/a_b)"))
            .isEqualTo("\\[Panel\\](https://evil.example/a_b)");
    }

    @Test
    void aBareAddressStaysClickableAndNeverHidesABracket() {
        assertThat(DiscordMarkdown.escape("see https://example.com/a_b*c?x=~1 and_more"))
            .isEqualTo("see https://example.com/a_b*c?x=~1 and\\_more");
        assertThat(DiscordMarkdown.escape("https://example.com/[a](https://evil.example)"))
            .isEqualTo("https://example.com/\\[a\\](https://evil.example)");
    }

    @Test
    void aMissingValueIsEmpty() {
        assertThat(DiscordMarkdown.escape(null)).isEmpty();
    }
}
