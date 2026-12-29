package gg.modl.backend.database.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CaseVariantsTest {
    @Test
    void onlyATermWithACasedLetterOutsideAsciiNeedsThem() {
        assertThat(CaseVariants.needed("É")).isTrue();
        assertThat(CaseVariants.needed("Steve привет")).isTrue();
        assertThat(CaseVariants.needed("Steve*[%.")).isFalse();
        assertThat(CaseVariants.needed("猫")).isFalse();
    }

    @Test
    void aGlobMatchesEveryCaseAndReadsItsOwnWildcardsLiterally() {
        assertThat(CaseVariants.glob("Éa1")).isEqualTo("*[éÉ][aA]1*");
        assertThat(CaseVariants.glob("猫*?[]")).isEqualTo("*猫[*][?][[]]*");
    }

    @Test
    void aRegexMatchesEveryCaseAndReadsItsOwnOperatorsLiterally() {
        assertThat(CaseVariants.regex("Éa1")).isEqualTo("[éÉ][aA]1");
        assertThat(CaseVariants.regex("\\.[]{}()*+?^$|%")).isEqualTo("\\\\\\.\\[\\]\\{\\}\\(\\)\\*\\+\\?\\^\\$\\|%");
    }

    @Test
    void aLetterWithATitleCaseMatchesAllThreeForms() {
        assertThat(CaseVariants.regex("\u01C6")).isEqualTo("[\u01C6\u01C4\u01C5]");
    }

    @Test
    void aLetterOutsideTheBasicPlaneStaysWhole() {
        assertThat(CaseVariants.needed("\uD801\uDC28")).isTrue();
        assertThat(CaseVariants.regex("\uD801\uDC28")).isEqualTo("[\uD801\uDC28\uD801\uDC00]");
    }
}
