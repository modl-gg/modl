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
    private static final Pattern SECTION_CODE = Pattern.compile("\\u00a7[0-9a-fk-orx]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_VALUE_CHARACTERS = Pattern.compile("[\\p{Cc}\\u2028\\u2029\\u202a-\\u202e\\u2066-\\u2069]");

    private final Map<String, ?> values;
    private final Map<String, String> plainValues;

    private PlaceholderValues(Map<String, ?> values) {
        this.values = values;
        this.plainValues = new HashMap<>();
        values.forEach((name, value) -> {
            if (value != null) plainValues.put(name, plain(value));
        });
    }

    static List<TextRun> insert(List<TextRun> runs, Map<String, ?> values) {
        if (values.isEmpty()) return runs;
        return new PlaceholderValues(values).insert(runs);
    }

    static String literal(String value) {
        return value.indexOf(LegacyCodes.SECTION) < 0 ? value : SECTION_CODE.matcher(value).replaceAll("");
    }

    static String value(String value) {
        return UNSAFE_VALUE_CHARACTERS.matcher(literal(value)).replaceAll("");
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
            Object value = values.get(matcher.group(1));
            if (value == null) continue;
            if (matcher.start() > copiedUpTo) append(inserted, run.withText(text.substring(copiedUpTo, matcher.start())).withStyle(style));
            style = value instanceof ChatText
                    ? insertRendered(inserted, run, style, (ChatText) value)
                    : insertLiteral(inserted, run, style, String.valueOf(value));
            copiedUpTo = matcher.end();
        }
        if (copiedUpTo == 0) {
            append(inserted, run);
        } else if (copiedUpTo < text.length()) {
            append(inserted, run.withText(text.substring(copiedUpTo)).withStyle(style));
        }
    }

    private static TextStyle insertLiteral(List<TextRun> inserted, TextRun run, TextStyle style, String value) {
        String text = value(value);
        if (!text.isEmpty()) append(inserted, run.withText(text).withStyle(style));
        return style;
    }

    private static TextStyle insertRendered(List<TextRun> inserted, TextRun run, TextStyle style, ChatText value) {
        TextStyle carried = style;
        for (TextRun valueRun : value.runs()) {
            carried = inherited(style, valueRun.style());
            if (valueRun.text().isEmpty()) continue;
            append(inserted, run.withText(valueRun.text()).withStyle(carried)
                    .withClick(valueRun.click() != null ? valueRun.click() : run.click())
                    .withHover(valueRun.hover() != null ? valueRun.hover() : run.hover()));
        }
        return carried;
    }

    private static TextStyle inherited(TextStyle outer, TextStyle value) {
        if (value.color() != null) return value;
        TextStyle combined = outer;
        for (Decoration decoration : value.decorations()) combined = combined.with(decoration);
        return combined;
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

    private static String plain(Object value) {
        return value instanceof ChatText ? ((ChatText) value).plainText() : value(String.valueOf(value));
    }
}
