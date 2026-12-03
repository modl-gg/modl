package gg.modl.backend.migration.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ImportEndTest {
    private static final Instant AT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void aLongDetailIsCutOnACodePointBoundary() {
        String emoji = "😀";
        String detail = "x".repeat(999) + emoji + "y".repeat(10);

        ImportEnd end = new ImportEnd(ImportEnding.IMPORT_FAILED, detail, AT);

        assertThat(end.detail()).isEqualTo("x".repeat(999) + emoji);
    }

    @Test
    void aBlankDetailIsDropped() {
        assertThat(new ImportEnd(ImportEnding.IMPORT_FAILED, " ", AT).detail()).isNull();
    }
}
