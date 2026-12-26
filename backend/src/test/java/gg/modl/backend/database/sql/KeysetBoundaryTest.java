package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class KeysetBoundaryTest {
    private static final List<JavaSource> SOURCES = JavaSource.under(Path.of("src", "main", "java"));
    private static final String KEYSET = "gg/modl/backend/database/Keyset.java";
    private static final Pattern ROW_COMPARISON = Pattern.compile(
        "\\brow\\s*\\((?:[^()]|\\([^()]*\\))*\\)\\s*\\.\\s*(gt|lt|ge|le|greaterThan|lessThan|greaterOrEqual|lessOrEqual)\\s*\\(");
    private static final Pattern SEEK = Pattern.compile("\\.\\s*seek(After|Before)?\\s*\\(");

    @Test
    void aCursorConditionIsBuiltOnlyByKeyset() {
        assertEquals(Set.of(), matchesOutsideKeyset(ROW_COMPARISON));
        assertEquals(Set.of(), matchesOutsideKeyset(SEEK));
    }

    @Test
    void theScanFindsARowComparisonAndLeavesRowListsAlone() {
        assertTrue(ROW_COMPARISON.matcher("DSL.row(A.CREATED_AT, A.ID)\n    .gt(after.createdAt(), after.id())").find());
        assertFalse(ROW_COMPARISON.matcher("DSL.row(A.PLAYER_ID, A.IP).in(held).and(A.ID.lt(last))").find());
    }

    private static Set<String> matchesOutsideKeyset(Pattern pattern) {
        Set<String> found = new TreeSet<>();
        for (JavaSource source : SOURCES) {
            if (source.path().equals(KEYSET)) {
                continue;
            }
            Matcher match = pattern.matcher(source.code());
            while (match.find()) {
                found.add(source.location(match.start()) + " " + match.group());
            }
        }
        return found;
    }
}
