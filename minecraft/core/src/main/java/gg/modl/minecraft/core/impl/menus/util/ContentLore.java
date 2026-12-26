package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.api.TextCut;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class ContentLore {
    static final int MAX_LINES = 15, MAX_LINE_WORDS = 7, MAX_LINE_CODE_POINTS = 40;
    private static final int MAX_PARAGRAPH_LENGTH = 2_000;
    private static final String CUT_KEY = "menus.common.content_cut";

    private static final Pattern EMPHASIS = Pattern.compile("```|\\*\\*|__|~~");
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`]*)`");
    private static final Pattern LINK = Pattern.compile("\\[([^\\[\\]]*)]\\([^)]*\\)");
    private static final Pattern LINE_PREFIX = Pattern.compile("^(?:#{1,6}\\s+|>\\s?)");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final List<ChatText> lines = new ArrayList<>();
    private boolean cut;

    private ContentLore() {}

    public static List<ChatText> of(@Nullable String content, LocaleManager locale) {
        ContentLore lore = new ContentLore();
        if (content != null) lore.addParagraphs(withoutTrailingSpace(StringUtil.unescapeNewlines(content)));
        if (lore.cut) lore.lines.add(locale.text(CUT_KEY));
        return lore.lines;
    }

    private static String withoutTrailingSpace(String text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }

    private void addParagraphs(String text) {
        int start = 0;
        while (start < text.length() && !cut) {
            int lineBreak = text.indexOf('\n', start);
            int end = lineBreak < 0 ? text.length() : lineBreak;
            addParagraph(text.substring(start, end));
            start = end + 1;
        }
    }

    private void addParagraph(String raw) {
        String paragraph = withoutMarkdown(TextCut.cut(raw, MAX_PARAGRAPH_LENGTH)).trim();
        if (paragraph.isEmpty()) addLine("");
        else wrap(paragraph);
        if (raw.length() > MAX_PARAGRAPH_LENGTH) cut = true;
    }

    private static String withoutMarkdown(String text) {
        String plain = EMPHASIS.matcher(text).replaceAll("");
        plain = INLINE_CODE.matcher(plain).replaceAll("$1");
        plain = LINK.matcher(plain).replaceAll("$1");
        return LINE_PREFIX.matcher(plain).replaceFirst("");
    }

    private void wrap(String paragraph) {
        StringBuilder line = new StringBuilder();
        int words = 0;
        for (String word : WHITESPACE.split(paragraph)) {
            for (String piece : pieces(word)) {
                if (words > 0 && (words == MAX_LINE_WORDS
                        || codePoints(line) + 1 + codePoints(piece) > MAX_LINE_CODE_POINTS)) {
                    addLine(line.toString());
                    if (cut) return;
                    line.setLength(0);
                    words = 0;
                }
                if (words > 0) line.append(' ');
                line.append(piece);
                words++;
            }
        }
        addLine(line.toString());
    }

    private static List<String> pieces(String word) {
        List<String> pieces = new ArrayList<>();
        int start = 0;
        while (start < word.length()) {
            int length = Math.min(MAX_LINE_CODE_POINTS, word.codePointCount(start, word.length()));
            int end = word.offsetByCodePoints(start, length);
            pieces.add(word.substring(start, end));
            start = end;
        }
        return pieces;
    }

    private static int codePoints(CharSequence text) {
        return Character.codePointCount(text, 0, text.length());
    }

    private void addLine(String line) {
        if (lines.size() == MAX_LINES) cut = true;
        else lines.add(ChatText.value(line));
    }
}
