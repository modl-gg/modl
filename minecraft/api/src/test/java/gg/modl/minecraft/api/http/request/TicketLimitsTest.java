package gg.modl.minecraft.api.http.request;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TicketLimitsTest {

    @Test
    void aValueWithinTheLimitIsKept() {
        String value = "lobby";

        assertSame(value, TicketLimits.cut(value, TicketLimits.CREATED_SERVER));
    }

    @Test
    void aLongerValueIsCutToTheLimit() {
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < TicketLimits.CREATED_SERVER + 10; i++) value.append('s');

        assertEquals(TicketLimits.CREATED_SERVER, TicketLimits.cut(value.toString(), TicketLimits.CREATED_SERVER).length());
    }

    @Test
    void aCutNeverSplitsASurrogatePair() {
        String value = "ab😀cd";

        assertEquals("ab", TicketLimits.cut(value, 3));
        assertEquals("ab😀", TicketLimits.cut(value, 4));
    }

    @Test
    void aNegativeLimitIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> TicketLimits.cut("value", -1));
    }
}
