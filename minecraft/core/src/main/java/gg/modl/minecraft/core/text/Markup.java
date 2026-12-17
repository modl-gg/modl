package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Markup {
    private static final char LINE_BREAK = '\n';
    private static final int HEX_RADIX = 16;
    private static final String CLICK = "click";
    private static final String HOVER = "hover";
    private static final String RESET = "reset";
    private static final String SHOW_TEXT = "show_text";
    private static final Map<String, NamedColor> COLORS = colors();
    private static final Map<String, Decoration> DECORATIONS = decorations();
    private static final Map<String, TextClick.Action> CLICK_ACTIONS = clickActions();
    private static final Set<String> COLOR_TAGS = new HashSet<>(Arrays.asList("color", "colour", "c"));
    private static final Set<String> LINE_BREAKS = new HashSet<>(Arrays.asList("br", "newline"));
    private static final Set<String> UNRENDERED_TAGS = new HashSet<>(Arrays.asList("rainbow", "gradient", "transition",
            "pride", "shadow", "insertion", "font", "key", "lang", "tr", "translate", "selector", "sel", "score", "nbt",
            "data", "sprite", "head"));

    private final String markup;
    private final RunWriter writer = new RunWriter();
    private final Deque<OpenTag> open = new ArrayDeque<>();
    private final StringBuilder legacy = new StringBuilder();

    private Markup(String markup) {
        this.markup = markup;
    }

    static List<TextRun> parse(String markup) {
        return new Markup(markup).parse();
    }

    private List<TextRun> parse() {
        int index = 0;
        while (index < markup.length()) {
            MarkupTag tag = markup.charAt(index) == '<' ? MarkupTag.at(markup, index) : null;
            if (tag != null && isMarkup(tag)) {
                apply(tag);
                index = tag.end;
            } else {
                legacy.append(markup.charAt(index));
                index++;
            }
        }
        flushLegacy();
        return writer.finish();
    }

    private void apply(MarkupTag tag) {
        if (LINE_BREAKS.contains(tag.name)) {
            if (!tag.closing) legacy.append(LINE_BREAK);
            return;
        }
        flushLegacy();
        if (tag.closing) {
            close(tag.name);
        } else if (RESET.equals(tag.name)) {
            open.clear();
            writer.style(TextStyle.PLAIN);
            writer.events(null, null);
        } else if (!UNRENDERED_TAGS.contains(tag.name)) {
            open.push(new OpenTag(tag.name, writer.style(), writer.click(), writer.hover()));
            openTag(tag);
        }
    }

    private void openTag(MarkupTag tag) {
        if (CLICK.equals(tag.name)) {
            TextClick click = click(tag);
            if (click != null) writer.events(click, writer.hover());
            return;
        }
        if (HOVER.equals(tag.name)) {
            if (tag.arguments.size() > 1 && SHOW_TEXT.equals(tag.argument(0))) {
                writer.events(writer.click(), ChatText.fromMarkup(tag.remainder(1)));
            }
            return;
        }
        Decoration decoration = DECORATIONS.get(tag.name);
        if (decoration != null) {
            writer.style(writer.style().with(decoration));
            return;
        }
        RunColor color = color(tag);
        if (color != null) writer.style(writer.style().withColor(color));
    }

    private void close(String name) {
        Iterator<OpenTag> tags = open.iterator();
        while (tags.hasNext()) {
            OpenTag tag = tags.next();
            if (!tag.name.equals(name)) continue;
            while (open.peek() != tag) open.pop();
            open.pop();
            writer.style(tag.style);
            writer.events(tag.click, tag.hover);
            return;
        }
    }

    private void flushLegacy() {
        if (legacy.length() == 0) return;
        LegacyCodes.parse(legacy.toString(), writer);
        legacy.setLength(0);
    }

    private static boolean isMarkup(MarkupTag tag) {
        String name = tag.name;
        return COLORS.containsKey(name) || DECORATIONS.containsKey(name) || COLOR_TAGS.contains(name)
                || LINE_BREAKS.contains(name) || UNRENDERED_TAGS.contains(name) || hexColor(name) != null
                || CLICK.equals(name) || HOVER.equals(name) || RESET.equals(name);
    }

    private static @Nullable TextClick click(MarkupTag tag) {
        if (tag.arguments.size() < 2) return null;
        TextClick.Action action = CLICK_ACTIONS.get(tag.argument(0));
        if (action == null) return null;
        String value = tag.remainder(1);
        switch (action) {
            case OPEN_URL:
                return TextClick.openUrl(value);
            case RUN_COMMAND:
                return TextClick.runCommand(value);
            case SUGGEST_COMMAND:
                return TextClick.suggestCommand(value);
            case COPY_TO_CLIPBOARD:
                return TextClick.copyToClipboard(value);
        }
        return null;
    }

    private static @Nullable RunColor color(MarkupTag tag) {
        String name = tag.name;
        if (COLOR_TAGS.contains(name)) {
            if (tag.arguments.isEmpty()) return null;
            name = tag.argument(0);
        }
        NamedColor named = COLORS.get(name);
        return named != null ? RunColor.of(named) : hexColor(name);
    }

    private static @Nullable RunColor hexColor(String name) {
        if (name.length() != 7 || name.charAt(0) != '#') return null;
        for (int index = 1; index < name.length(); index++) {
            if (Character.digit(name.charAt(index), HEX_RADIX) < 0) return null;
        }
        return RunColor.rgb(Integer.parseInt(name.substring(1), HEX_RADIX));
    }

    private static Map<String, NamedColor> colors() {
        Map<String, NamedColor> colors = new HashMap<>();
        for (NamedColor color : NamedColor.values()) colors.put(color.name().toLowerCase(Locale.ROOT), color);
        colors.put("grey", NamedColor.GRAY);
        colors.put("dark_grey", NamedColor.DARK_GRAY);
        return Collections.unmodifiableMap(colors);
    }

    private static Map<String, Decoration> decorations() {
        Map<String, Decoration> decorations = new HashMap<>();
        for (Decoration decoration : Decoration.values()) decorations.put(decoration.name().toLowerCase(Locale.ROOT), decoration);
        decorations.put("underline", Decoration.UNDERLINED);
        decorations.put("b", Decoration.BOLD);
        decorations.put("i", Decoration.ITALIC);
        decorations.put("em", Decoration.ITALIC);
        decorations.put("u", Decoration.UNDERLINED);
        decorations.put("st", Decoration.STRIKETHROUGH);
        decorations.put("obf", Decoration.OBFUSCATED);
        return Collections.unmodifiableMap(decorations);
    }

    private static Map<String, TextClick.Action> clickActions() {
        Map<String, TextClick.Action> actions = new HashMap<>();
        for (TextClick.Action action : TextClick.Action.values()) actions.put(action.name().toLowerCase(Locale.ROOT), action);
        return Collections.unmodifiableMap(actions);
    }

    private static final class OpenTag {
        private final String name;
        private final TextStyle style;
        private final @Nullable TextClick click;
        private final @Nullable ChatText hover;

        private OpenTag(String name, TextStyle style, @Nullable TextClick click, @Nullable ChatText hover) {
            this.name = name;
            this.style = style;
            this.click = click;
            this.hover = hover;
        }
    }
}
