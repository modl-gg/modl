package gg.modl.minecraft.core.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PaginationTest {
    @Test
    void clampsAPageBeyondTheLastToTheLastPage() {
        Pagination.Page page = Pagination.paginate(25, 10, 99);

        assertEquals(3, page.getPage());
        assertEquals(3, page.getTotalPages());
        assertEquals(20, page.getStart());
        assertEquals(25, page.getEnd());
        assertFalse(page.hasNextPage());
    }

    @Test
    void printFlagsSelectAPageOnlyWhenPrintingIsAsked() {
        assertEquals(1, Pagination.parsePrintFlags("-p"));
        assertEquals(3, Pagination.parsePrintFlags("PRINT 3"));
        assertEquals(0, Pagination.parsePrintFlags("3"));
        assertEquals(0, Pagination.parsePrintFlags(null));
        assertFalse(Pagination.isPrintFlag(null));
    }

    @Test
    void anEmptyListHasOneEmptyPage() {
        Pagination.Page page = Pagination.paginate(0, 10, 4);

        assertEquals(1, page.getPage());
        assertEquals(1, page.getTotalPages());
        assertEquals(0, page.getStart());
        assertEquals(0, page.getEnd());
    }
}
