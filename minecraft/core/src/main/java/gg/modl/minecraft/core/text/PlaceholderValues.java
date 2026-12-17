package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PlaceholderValues {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

    private final Map<String, String> values;
    private final Map<String, String> plainValues;

    private PlaceholderValues(Map<String, String> values) {
        this.values = values;
        this.plainValues = new HashMap<>();
        values.forEach((name, value) -> {
            if (value != null) plainValues.put(name, plain(value));
        });
    }

    static List<TextRun> insert(List<TextRun> runs, Map<String, String> values) {
        if (values.isEmpty()) return runs;
        return new PlaceholderValues(values).insert(runs);
    }

    private List<TextRun> insert(List<TextRun> runs) {
        List<TextRun> inserted = new ArrayList<>(runs.size());
        for (TextRun run : runs) insertInto(inserted, run);
        return inserted;
    }

    private void insertInto(List<TextRun> inserted, TextRun template) {
        TextRun run = withEvents(template);
        String text = run.text();
        Matcher matcher = PLACEHOLDER.matcher(text);
        TextStyle style = run.style();
        int copiedUpTo = 0;
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            if (value == null) continue;
            if (matcher.start() > copiedUpTo) append(inserted, run.withText(text.substring(copiedUpTo, matcher.start())).withStyle(style));
            for (TextRun valueRun : LegacyCodes.parseSectionCodes(value, style)) {
                if (!valueRun.text().isEmpty()) append(inserted, run.withText(valueRun.text()).withStyle(valueRun.style()));
                style = valueRun.style();
            }
            copiedUpTo = matcher.end();
        }
        if (copiedUpTo == 0) {
            append(inserted, run);
        } else if (copiedUpTo < text.length()) {
            append(inserted, run.withText(text.substring(copiedUpTo)).withStyle(style));
        }
    }

    private static void append(List<TextRun> inserted, TextRun run) {
        int last = inserted.size() - 1;
        TextRun previous = last < 0 ? null : inserted.get(last);
        if (previous != null && sameLook(previous, run)) {
            inserted.set(last, previous.withText(previous.text() + run.text()));
        } else {
            inserted.add(run);
        }
    }

    private static boolean sameLook(TextRun first, TextRun second) {
        return first.style().equals(second.style())
                && Objects.equals(first.click(), second.click())
                && Objects.equals(first.hover(), second.hover());
    }

    private TextRun withEvents(TextRun run) {
        TextClick click = run.click();
        ChatText hover = run.hover();
        return run.withClick(click == null ? null : click.withValue(Placeholders.substitute(click.value(), plainValues)))
                .withHover(insertedHover(hover));
    }

    private @Nullable ChatText insertedHover(@Nullable ChatText hover) {
        return hover == null ? null : ChatText.of(insert(hover.runs()));
    }

    private static String plain(String value) {
        StringBuilder plain = new StringBuilder(value.length());
        for (TextRun run : LegacyCodes.parseSectionCodes(value, TextStyle.PLAIN)) plain.append(run.text());
        return plain.toString();
    }
}
