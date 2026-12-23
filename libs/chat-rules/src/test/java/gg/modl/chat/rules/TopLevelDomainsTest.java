package gg.modl.chat.rules;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TopLevelDomainsTest {
    private static final TopLevelDomains DOMAINS = TopLevelDomains.INSTANCE;

    @Test
    void theTableHoldsTheRootZoneInBothForms() {
        assertTrue(DOMAINS.contains("com"));
        assertTrue(DOMAINS.contains("gg"));
        assertTrue(DOMAINS.contains("xn--p1ai"));
        assertTrue(DOMAINS.contains("\u0440\u0444"));
        assertFalse(DOMAINS.contains("thanks"));
        assertFalse(DOMAINS.contains("smith"));
        assertFalse(DOMAINS.contains("example"));
        assertTrue(DOMAINS.size() > 1500);
    }

    @Test
    void everyChatWordExemptionIsADelegatedDomain() {
        for (String label : LinkScanner.CHAT_WORD_TOP_LEVEL_DOMAINS) {
            assertTrue(DOMAINS.contains(label), label);
        }
    }

    @Test
    void theTableNamesItsVersionAndDigest() {
        assertTrue(DOMAINS.version().matches("\\d{10}"), DOMAINS.version());
        assertEquals(64, DOMAINS.sha256().length());
    }
}
