package gg.modl.backend.knowledgebase.service;

import com.github.slugify.Slugify;
import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.text.TextLimits;
import java.util.function.Predicate;
import org.jooq.TableField;

public final class KnowledgebaseSlugs {
    private static final Slugify SLUGIFY = Slugify.builder().build();

    private KnowledgebaseSlugs() {
    }

    public static String base(String text, String fallback, TableField<?, String> column) {
        String slugified = SLUGIFY.slugify(text);
        return fitted(slugified.isBlank() ? fallback : slugified, "", TextLimits.limit(column));
    }

    static String unused(String text, String fallback, TableField<?, String> column, Predicate<String> taken) {
        String base = base(text, fallback, column);
        int limit = TextLimits.limit(column);
        String slug = base;
        for (int suffix = 1; taken.test(slug); suffix++) {
            slug = fitted(base, "-" + suffix, limit);
        }
        return slug;
    }

    private static String fitted(String base, String suffix, int limit) {
        return CappedText.of(base, limit - suffix.length()) + suffix;
    }
}
