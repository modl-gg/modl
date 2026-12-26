package gg.modl.backend.webhook;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class DiscordEmbedLimits {
    static final int TOTAL = 6000;
    static final String BLANK_NAME = "\u200B";

    private static final int TITLE = 256;
    private static final int DESCRIPTION = 4096;
    private static final int FIELD_NAME = 256;
    private static final int FIELD_VALUE = 1024;
    private static final int FIELDS = 25;
    private static final String ELLIPSIS = "...";

    private DiscordEmbedLimits() {
    }

    record Field(String name, String value, boolean inline, boolean whole) {
        int length() {
            return codePoints(name) + codePoints(value);
        }

        Field withValue(String newValue) {
            return new Field(name, newValue, inline, whole);
        }
    }

    record Embed(String title, String description, List<Field> fields) {
        int length() {
            return codePoints(title) + codePoints(description) + lengthOf(fields);
        }
    }

    static Embed fit(String title, String description, List<Field> fields) {
        return fit(title, description, fields, TOTAL);
    }

    static Embed fit(String title, String description, List<Field> fields, int total) {
        List<Field> shown = fields.stream()
            .filter(field -> !field.value().isBlank())
            .map(DiscordEmbedLimits::withinFieldLimits)
            .toList();
        List<Field> whole = shown.stream().filter(Field::whole).limit(FIELDS).toList();
        int reserved = lengthOf(whole);
        if (reserved > total) {
            return fit(title, description, shown.stream().map(DiscordEmbedLimits::cuttable).toList(), total);
        }
        int free = total - reserved;
        String fittedTitle = fitTitle(title, free);
        String fittedDescription = cut(description, descriptionRoom(fittedTitle, free));
        int room = free - codePoints(fittedTitle) - codePoints(fittedDescription);
        return new Embed(fittedTitle, fittedDescription, fitFields(shown, whole.size(), room));
    }

    static int descriptionRoom(String title, int total) {
        return Math.min(DESCRIPTION, total - codePoints(fitTitle(title, total)));
    }

    private static String fitTitle(String title, int total) {
        return cut(title, Math.min(TITLE, total));
    }

    private static List<Field> fitFields(List<Field> fields, int wholeFields, int room) {
        List<Field> fitted = new ArrayList<>();
        CuttableFields cuttable = new CuttableFields(fitted, FIELDS - wholeFields, room);
        int wholeLeft = wholeFields;
        for (Field field : fields) {
            if (!field.whole()) {
                cuttable.offer(field);
            } else if (wholeLeft > 0) {
                fitted.add(field);
                wholeLeft--;
            }
        }
        return List.copyOf(fitted);
    }

    private static Field withinFieldLimits(Field field) {
        String name = field.name().isBlank() ? BLANK_NAME : cut(field.name(), FIELD_NAME);
        return new Field(name, cut(field.value(), FIELD_VALUE), field.inline(), field.whole());
    }

    private static Field cuttable(Field field) {
        return new Field(field.name(), field.value(), field.inline(), false);
    }

    static String cut(String text, int maxCodePoints) {
        if (codePoints(text) <= maxCodePoints) {
            return text;
        }
        if (maxCodePoints <= ELLIPSIS.length()) {
            return "";
        }
        int end = text.offsetByCodePoints(0, maxCodePoints - ELLIPSIS.length());
        return text.substring(0, end) + ELLIPSIS;
    }

    static int codePoints(String text) {
        return text.codePointCount(0, text.length());
    }

    private static int lengthOf(List<Field> fields) {
        return fields.stream().mapToInt(Field::length).sum();
    }

    private static final class CuttableFields {
        private final List<Field> fitted;
        private int places;
        private int room;
        private boolean full;
        private @Nullable Field last;
        private int lastIndex;

        private CuttableFields(List<Field> fitted, int places, int room) {
            this.fitted = fitted;
            this.places = places;
            this.room = room;
        }

        private void offer(Field field) {
            if (full) {
                return;
            }
            int valueRoom = room - codePoints(field.name());
            if (places > 0 && codePoints(field.value()) <= valueRoom) {
                add(field);
                return;
            }
            full = true;
            if (places > 0 && valueRoom > ELLIPSIS.length()) {
                add(field.withValue(cut(field.value(), valueRoom)));
            } else if (last != null) {
                fitted.set(lastIndex, last.withValue(endWithEllipsis(last.value())));
            }
        }

        private void add(Field field) {
            last = field;
            lastIndex = fitted.size();
            fitted.add(field);
            places--;
            room -= field.length();
        }

        private static String endWithEllipsis(String value) {
            if (value.endsWith(ELLIPSIS)) {
                return value;
            }
            int length = codePoints(value);
            return length <= ELLIPSIS.length()
                ? ELLIPSIS
                : value.substring(0, value.offsetByCodePoints(0, length - ELLIPSIS.length())) + ELLIPSIS;
        }
    }
}
