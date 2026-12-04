package gg.modl.backend.hostedimport.controller;

import static org.assertj.core.api.Assertions.assertThat;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import gg.modl.backend.hostedimport.archive.ArchiveLimits;
import gg.modl.proto.modl.v1.BeginHostedImportUploadRequest;
import org.junit.jupiter.api.Test;

class BeginUploadRequestRulesTest {
    private final Validator validator = ValidatorFactory.newBuilder().build();

    @Test
    void anOversizedArchiveReachesTheServiceSoItCanAnswerTooLarge() throws ValidationException {
        assertThat(valid(ArchiveLimits.MAX_ARCHIVE_BYTES)).isTrue();
        assertThat(valid(ArchiveLimits.MAX_ARCHIVE_BYTES + 1)).isTrue();
        assertThat(valid(Long.MAX_VALUE)).isTrue();
    }

    @Test
    void anEmptyOrNegativeSizeIsRefused() throws ValidationException {
        assertThat(valid(0)).isFalse();
        assertThat(valid(-1)).isFalse();
    }

    private boolean valid(long sizeBytes) throws ValidationException {
        return validator.validate(BeginHostedImportUploadRequest.newBuilder().setSizeBytes(sizeBytes)
            .setFileName("export.zip").build()).isSuccess();
    }
}
