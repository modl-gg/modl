package gg.modl.backend.database.text;

import org.jooq.Condition;
import org.jooq.Context;
import org.jooq.Field;
import org.jooq.SQLDialect;
import org.jooq.impl.CustomCondition;
import org.jooq.impl.CustomField;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;

public final class FreeText {
    private static final String BINARY_COLLATION = "C";
    private static final String TERM = "search_term";
    private static final String GLOB = "glob";

    private FreeText() {
    }

    public static Condition contains(Field<String> column, String term) {
        Condition folded = column.containsIgnoreCase(termFoldedLikeItsColumn(term));
        if (!CaseVariants.needed(term)) {
            return folded;
        }
        return CustomCondition.of(context -> context.visit(switch (context.family()) {
            case SQLITE -> DSL.function(DSL.name(GLOB), SQLDataType.INTEGER, DSL.val(CaseVariants.glob(term)), column).eq(1);
            case POSTGRES -> column.likeRegex(CaseVariants.regex(term));
            default -> folded;
        }));
    }

    private static Field<String> termFoldedLikeItsColumn(String term) {
        return CustomField.of(TERM, SQLDataType.VARCHAR, context -> context.visit(boundTerm(context, term)));
    }

    private static Field<String> boundTerm(Context<?> context, String term) {
        Field<String> bound = DSL.val(term, SQLDataType.VARCHAR);
        return context.family() == SQLDialect.POSTGRES ? bound.collate(DSL.collation(BINARY_COLLATION)) : bound;
    }
}
