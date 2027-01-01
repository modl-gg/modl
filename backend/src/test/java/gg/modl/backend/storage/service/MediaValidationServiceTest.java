package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MediaValidationServiceTest {
    private final StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
    private final MediaValidationService validation = new MediaValidationService(limits);

    @BeforeEach
    void setUp() {
        for (MediaCategory category : MediaCategory.values()) {
            when(limits.maxUploadBytes(category)).thenReturn(1000L);
            when(limits.maxPublicUploadBytes(category)).thenReturn(1000L);
        }
    }

    @Test
    void everyEndingOfACategoryIsTakenWithItsOwnContentTypeOnly() {
        for (String uploadType : List.of("ticket", "appeal", "evidence", "article")) {
            for (UploadFormat format : MediaCategory.fromUploadType(uploadType).orElseThrow().formats()) {
                for (String ending : format.endings()) {
                    assertThat(rejection("file." + ending, format.contentType(), uploadType)).as(ending).isEmpty();
                    assertThat(rejection("FILE." + ending.toUpperCase(Locale.ROOT), format.contentType(), uploadType)).as(ending).isEmpty();
                    assertThat(rejection("file." + ending, "text/html", uploadType)).as(ending).isPresent();
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.exe", "a.exe.", "a.png.exe", "a.png.exe...", "a.lnk", "a.hta", "a.reg", "a.html", "a.svg", "a.jar",
        "a.modlreplay", "a.modlvoice", "png", ".png", "a", "a.", "a.png ", "a.png/b"})
    void aNameWithoutAKnownEndingIsRefused(String fileName) {
        assertThat(rejection(fileName, "image/png", "evidence")).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.exe.png", "a.png.", "C:\\shots\\a.png", "a b.png"})
    void theStoredNameDecides(String fileName) {
        assertThat(rejection(fileName, "image/png", "evidence")).isEmpty();
    }

    @Test
    void aLongNameIsJudgedByTheEndingThatIsStored() {
        assertThat(rejection("a".repeat(300) + ".png", "image/png", "ticket")).isEmpty();
        assertThat(rejection("a".repeat(300) + ".exe", "image/png", "ticket")).isPresent();
        assertThat(rejection("a".repeat(123) + ".exe" + "b".repeat(50), "image/png", "ticket")).isPresent();
    }

    @ParameterizedTest
    @CsvSource({"article, mods.zip, application/zip", "article, clip.mp4, video/mp4", "server-icon, notes.txt, text/plain",
        "ticket, shot.png, image/jpeg", "ticket, mods.zip, application/x-zip-compressed"})
    void aTypeOutsideTheCategoryOrPairIsRefused(String uploadType, String fileName, String contentType) {
        assertThat(rejection(fileName, contentType, uploadType)).isPresent();
    }

    private Optional<String> rejection(String fileName, String contentType, String uploadType) {
        return validation.rejectionOf(fileName, contentType, 10L, uploadType, false);
    }
}
