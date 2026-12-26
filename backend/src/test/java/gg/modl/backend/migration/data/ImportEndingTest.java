package gg.modl.backend.migration.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ImportEndingTest {
    @Test
    void aPluginReportsOnlyWhatHappenedOnItsOwnSide() {
        assertThat(Arrays.stream(ImportEnding.values()).filter(ImportEnding::mayBeReportedByPlugin))
            .containsExactly(ImportEnding.CANCELLED, ImportEnding.INTERRUPTED, ImportEnding.EXPORT_FAILED,
                ImportEnding.UPLOAD_FAILED, ImportEnding.FILE_TOO_LARGE);
    }
}
