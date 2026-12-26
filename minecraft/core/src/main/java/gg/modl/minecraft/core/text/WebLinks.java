package gg.modl.minecraft.core.text;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WebLinks {
    private static final String URI_CHARACTERS = "[A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]";
    private static final Pattern WEB_ADDRESS =
            Pattern.compile("(?<![A-Za-z0-9])https?://" + URI_CHARACTERS + "+", Pattern.CASE_INSENSITIVE);
    private static final String TRAILING_PUNCTUATION = ".,;:!?)'\"";

    private WebLinks() {
    }

    static List<TextRun> link(List<TextRun> runs) {
        List<TextRun> linked = new ArrayList<>(runs.size());
        for (TextRun run : runs) linkInto(linked, run);
        return linked;
    }

    private static void linkInto(List<TextRun> linked, TextRun run) {
        if (run.click() != null) {
            linked.add(run);
            return;
        }
        String text = run.text();
        Matcher matcher = WEB_ADDRESS.matcher(text);
        int copiedUpTo = 0;
        while (matcher.find()) {
            int end = withoutTrailingPunctuation(text, matcher.start(), matcher.end());
            String address = text.substring(matcher.start(), end);
            if (!isWebAddress(address)) continue;
            if (matcher.start() > copiedUpTo) linked.add(run.withText(text.substring(copiedUpTo, matcher.start())));
            linked.add(run.withText(address).withClick(TextClick.openUrl(address)));
            copiedUpTo = end;
        }
        if (copiedUpTo == 0) {
            linked.add(run);
        } else if (copiedUpTo < text.length()) {
            linked.add(run.withText(text.substring(copiedUpTo)));
        }
    }

    private static int withoutTrailingPunctuation(String text, int start, int end) {
        int unopenedBrackets = unopenedBrackets(text, start, end);
        int trimmed = end;
        while (trimmed > start) {
            char last = text.charAt(trimmed - 1);
            if (last == ']' && unopenedBrackets > 0) unopenedBrackets--;
            else if (TRAILING_PUNCTUATION.indexOf(last) < 0) break;
            trimmed--;
        }
        return trimmed;
    }

    private static int unopenedBrackets(String text, int start, int end) {
        int unopened = 0;
        for (int index = start; index < end; index++) {
            char character = text.charAt(index);
            if (character == ']') unopened++;
            else if (character == '[') unopened--;
        }
        return unopened;
    }

    private static boolean isWebAddress(String address) {
        try {
            URI uri = new URI(address);
            return uri.getHost() != null && !uri.getHost().isEmpty();
        } catch (URISyntaxException malformed) {
            return false;
        }
    }
}
