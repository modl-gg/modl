package gg.modl.backend.webhook;

import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class DiscordMarkdown {
    private static final String ESCAPE = "\\";
    private static final Pattern MARKDOWN = Pattern.compile(
        "(?<address>https?://[^\\s\\[\\]<>\\\\`]+)|(?<indent>^[ \\t]*)(?<block>[#-])|(?<inline>[\\\\*_~|\\[\\]<>`])",
        Pattern.MULTILINE);

    private DiscordMarkdown() {
    }

    public static String escape(@Nullable String value) {
        return value == null ? "" : MARKDOWN.matcher(value).replaceAll(match -> Matcher.quoteReplacement(escaped(match)));
    }

    private static String escaped(MatchResult match) {
        if (match.group("address") != null) {
            return match.group();
        }
        if (match.group("block") != null) {
            return match.group("indent") + ESCAPE + match.group("block");
        }
        return ESCAPE + match.group();
    }
}
