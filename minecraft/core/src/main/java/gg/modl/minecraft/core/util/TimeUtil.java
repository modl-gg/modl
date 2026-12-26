package gg.modl.minecraft.core.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TimeUtil {
    public static final long NO_DURATION = -1L;

    private static final long MILLIS_PER_SECOND = 1000L,
            MILLIS_PER_MINUTE = 60 * MILLIS_PER_SECOND,
            MILLIS_PER_HOUR = 60 * MILLIS_PER_MINUTE,
            MILLIS_PER_DAY = 24 * MILLIS_PER_HOUR,
            MILLIS_PER_WEEK = 7 * MILLIS_PER_DAY,
            MILLIS_PER_MONTH = 30 * MILLIS_PER_DAY,
            MILLIS_PER_YEAR = 365 * MILLIS_PER_DAY;
    private static final Map<String, Long> UNIT_MILLIS = unitMillis();
    private static final Pattern DURATION = Pattern.compile("(?:\\d+(?:" + unitAlternatives() + "))+");
    private static final Pattern TERM = Pattern.compile("(\\d+)([a-z]+)");

    private TimeUtil() {}

    public static long getDuration(String arg) {
        String text = arg.toLowerCase(Locale.ROOT);
        if (!DURATION.matcher(text).matches()) return NO_DURATION;
        try {
            long total = 0;
            Matcher term = TERM.matcher(text);
            while (term.find()) {
                long count = Long.parseLong(term.group(1));
                Long unit = UNIT_MILLIS.get(term.group(2));
                if (count == 0 || unit == null) return NO_DURATION;
                total = Math.addExact(total, Math.multiplyExact(count, unit));
            }
            return total > 0 ? total : NO_DURATION;
        } catch (NumberFormatException | ArithmeticException outOfRange) {
            return NO_DURATION;
        }
    }

    private static Map<String, Long> unitMillis() {
        Map<String, Long> units = new HashMap<>();
        register(units, MILLIS_PER_SECOND, "seconds", "second", "secs", "sec", "s");
        register(units, MILLIS_PER_MINUTE, "minutes", "minute", "mins", "min", "m");
        register(units, MILLIS_PER_HOUR, "hours", "hour", "hrs", "hr", "h");
        register(units, MILLIS_PER_DAY, "days", "day", "d");
        register(units, MILLIS_PER_WEEK, "weeks", "week", "w");
        register(units, MILLIS_PER_MONTH, "months", "month", "mos", "mo");
        register(units, MILLIS_PER_YEAR, "years", "year", "yrs", "yr", "y");
        return Collections.unmodifiableMap(units);
    }

    private static void register(Map<String, Long> units, long millis, String... names) {
        for (String name : names) units.put(name, millis);
    }

    private static String unitAlternatives() {
        List<String> names = new ArrayList<>(UNIT_MILLIS.keySet());
        names.sort((first, second) -> second.length() != first.length()
                ? second.length() - first.length()
                : first.compareTo(second));
        return String.join("|", names);
    }
}