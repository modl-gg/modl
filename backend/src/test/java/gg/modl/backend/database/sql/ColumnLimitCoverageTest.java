package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.database.jooq.DefaultSchema;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.jooq.Field;
import org.jooq.Table;
import org.junit.jupiter.api.Test;

class ColumnLimitCoverageTest {
    private static final List<JavaSource> SOURCES = JavaSource.under(Path.of("src", "main", "java")).stream()
        .filter(source -> !source.path().startsWith("gg/modl/backend/database/jooq/"))
        .toList();
    private static final Set<String> KEYS_COPIED_FROM_STORED_PARENTS = Set.of(
        "PUNISHMENT_FILES.PUNISHMENT_ID",
        "PUNISHMENT_FILES.STORAGE_KEY",
        "STAFF_ROLE_PERMISSIONS.ROLE_ID",
        "STAFF_TICKET_SUBSCRIPTIONS.STAFF_ID",
        "TICKET_FILES.STORAGE_KEY",
        "TICKET_FILES.TICKET_ID");
    private static final String GUARDS = String.join("|",
        "require", "requireIfPresent", "identityIfPresent", "fitIfPresent", "canMatch", "matches", "matchable", "matchesAny", "differsFrom", "matchesIdentity", "identity",
        "fit", "fitOrNull", "reference", "sortedValues", "valueOrUnchanged", "updateText", "storableKeys");
    private static final String COLUMN = "([A-Z][A-Z0-9_]*\\.[A-Z][A-Z0-9_]*)";
    private static final Set<String> USED = columnsMatching("(?<!\\w)(?=" + COLUMN + "(?!\\w))");
    private static final Set<String> GUARDED = columnsMatching("(?<!\\w)(?:" + GUARDS + ")\\(\\s*(?:Tables\\.)?" + COLUMN + "\\s*,");

    @Test
    void everyBoundedColumnTheCodeUsesPassesATextGuard() {
        Set<String> usedBounded = new TreeSet<>();
        Set<String> unguarded = new TreeSet<>();
        for (Table<?> table : DefaultSchema.DEFAULT_SCHEMA.getTables()) {
            for (Field<?> field : table.fields()) {
                String column = javaName(table, field);
                if (isBoundedText(field) && USED.contains(column)) {
                    usedBounded.add(column);
                    if (!KEYS_COPIED_FROM_STORED_PARENTS.contains(column) && !GUARDED.contains(column)) {
                        unguarded.add(column);
                    }
                }
            }
        }

        assertFalse(usedBounded.isEmpty());
        assertEquals(Set.of(), unguarded);
    }

    @Test
    void anUnguardedKeyColumnIsAForeignKeyToAGuardedColumnOfTheSameLength() {
        Set<String> verified = new TreeSet<>();
        for (Table<?> table : DefaultSchema.DEFAULT_SCHEMA.getTables()) {
            table.getReferences().forEach(key -> {
                Field<?> child = key.getFields().getFirst();
                String column = javaName(table, child);
                if (KEYS_COPIED_FROM_STORED_PARENTS.contains(column)) {
                    Field<?> parent = key.getKeyFields().getFirst();
                    assertEquals(parent.getDataType().length(), child.getDataType().length(), column);
                    assertTrue(GUARDED.contains(javaName(key.getKey().getTable(), parent)), column);
                    verified.add(column);
                }
            });
        }

        assertEquals(new TreeSet<>(KEYS_COPIED_FROM_STORED_PARENTS), verified);
    }

    private static boolean isBoundedText(Field<?> field) {
        return field.getType() == String.class && field.getDataType().length() > 0;
    }

    private static Set<String> columnsMatching(String expression) {
        Pattern pattern = Pattern.compile(expression);
        Set<String> columns = new HashSet<>();
        for (JavaSource source : SOURCES) {
            pattern.matcher(source.code()).results().forEach(match -> columns.add(match.group(1)));
        }
        return Set.copyOf(columns);
    }

    private static String javaName(Table<?> table, Field<?> field) {
        return (table.getName().substring(TableNamePrefixTest.PREFIX.length()) + "." + field.getName()).toUpperCase(Locale.ROOT);
    }
}
