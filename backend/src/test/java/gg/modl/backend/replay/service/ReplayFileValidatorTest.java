package gg.modl.backend.replay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.hostedimport.LegacyReplays;
import gg.modl.minecraft.replay.format.ReplayFileFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReplayFileValidatorTest {
    private final ReplayFileValidator validator = new ReplayFileValidator();

    @Test
    void aValidReplayReportsItsFormatVersion() throws IOException {
        ReplayFileCheck check = validator.check(new ByteArrayInputStream(ReplayFiles.minimal()));

        assertThat(check.problem()).isNull();
        assertThat(check.formatVersion()).isEqualTo(ReplayFileFormat.FORMAT_VERSION);
    }

    @Test
    void aFormatProblemIsReportedWithTheScanReason() throws IOException {
        ReplayFileCheck check = validator.check(new ByteArrayInputStream(ReplayFiles.of(List.of(ReplayFiles.header()))));

        assertThat(check.problem()).isEqualTo("missing end frame");
    }

    @Test
    void anUploadMustBeTheCurrentFormat() throws IOException {
        ReplayFileCheck check = validator.check(new ByteArrayInputStream(LegacyReplays.minimal(4)));

        assertThat(check.problem()).isEqualTo("Unsupported replay format version 4");
    }

    @Test
    void aStoredReplayOfAnyKnownFormatReportsItsVersion() throws IOException {
        assertThat(validator.checkAnyVersion(new ByteArrayInputStream(LegacyReplays.minimal(4))).formatVersion()).isEqualTo(4);
        assertThat(validator.checkAnyVersion(new ByteArrayInputStream(ReplayFiles.minimal())).formatVersion())
            .isEqualTo(ReplayFileFormat.FORMAT_VERSION);
        assertThat(validator.checkAnyVersion(new ByteArrayInputStream(LegacyReplays.minimal(6))).problem()).isNotNull();
    }

    @Test
    void aReadFailureOfTheSourceIsNotAFormatProblem() {
        byte[] file = ReplayFiles.minimal();
        InputStream failing = new SequenceInputStream(new ByteArrayInputStream(file, 0, 8), new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("connection reset");
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                throw new IOException("connection reset");
            }
        });

        assertThatThrownBy(() -> validator.check(failing)).isInstanceOf(IOException.class).hasMessage("connection reset");
    }
}
