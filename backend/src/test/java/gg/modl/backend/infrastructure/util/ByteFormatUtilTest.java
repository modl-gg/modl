package gg.modl.backend.infrastructure.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ByteFormatUtilTest {
    private Locale previous;

    @BeforeEach
    void useAGermanHost() {
        previous = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
    }

    @AfterEach
    void restoreTheHostLocale() {
        Locale.setDefault(previous);
    }

    @Test
    void sizesUseADecimalPointWhateverTheHostLocale() {
        assertThat(ByteFormatUtil.format(1536)).isEqualTo("1.50 KB");
        assertThat(ByteFormatUtil.formatCompact(1_610_612_736L)).isEqualTo("1.5 GB");
    }

    @Test
    void aCompactSizeBelowOneKilobyteIsShownInBytes() {
        assertThat(ByteFormatUtil.formatCompact(300)).isEqualTo("300 B");
        assertThat(ByteFormatUtil.formatCompact(2048)).isEqualTo("2 KB");
    }
}
