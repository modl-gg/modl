package gg.modl.backend.theme.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageOrigins;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.s3.S3Origins;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.theme.data.PublicSiteTheme;
import gg.modl.backend.theme.data.ThemeColorScheme;
import gg.modl.backend.theme.data.ThemeFont;
import gg.modl.backend.theme.data.ThemeRadius;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PublicThemeServiceTest {
    private static final String OWNER = "owner@example.com";
    private static final String UPLOADED = "/v1/storage/objects/modl_instance/theme_background/a.png";
    private static final StorageOrigins STORAGE = () -> Set.of("http://minio.local:9000");
    private static final StoredMediaLinks MEDIA_LINKS = new StoredMediaLinks(mock(ObjectStorage.class));

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private PublicThemeService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new PublicThemeService(kit.documents(), kit.unitOfWork(), audits.auditor(), STORAGE, MEDIA_LINKS);
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void theDefaultThemeChangesNothing() {
        assertThat(service.current()).isEqualTo(PublicSiteTheme.DEFAULT);
        assertThat(service.versioned().version()).isZero();
    }

    @Test
    void aSavedThemeIsNormalizedSurvivesARestartAndIsAuditedByField() {
        PublicSiteTheme requested = new PublicSiteTheme(" #FF8800 ", "", "#0B1020", UPLOADED, ThemeFont.INTER,
            ThemeRadius.LARGE, ThemeColorScheme.DARK);

        VersionedSettings<PublicSiteTheme> saved = service.change(kit.server(), OWNER, 0, requested);

        assertThat(saved.data().primaryColor()).isEqualTo("#ff8800");
        assertThat(saved.data().backgroundColor()).isEqualTo("#0b1020");
        PublicThemeService restarted =
            new PublicThemeService(kit.documents(), kit.unitOfWork(), audits.auditor(), STORAGE, MEDIA_LINKS);
        assertThat(restarted.current()).isEqualTo(saved.data());
        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(OWNER,
            "Changed the public site theme: primary color, background color, background image, font, corner radius, default color scheme"));
    }

    @Test
    void savingTheSameThemeAgainIsNotAudited() {
        service.change(kit.server(), OWNER, 0, PublicSiteTheme.DEFAULT);

        assertThat(audits.entries()).isEmpty();
    }

    @Test
    void aStaleVersionIsRefused() {
        service.change(kit.server(), OWNER, 0, withPrimary("#112233"));

        assertThatThrownBy(() -> service.change(kit.server(), OWNER, 0, withPrimary("#445566")))
            .isInstanceOf(StaleClientVersionException.class);
        assertThat(service.current().primaryColor()).isEqualTo("#112233");
    }

    @ParameterizedTest
    @ValueSource(strings = {"red", "#fff", "#12345g", "#1234567", "rgb(1,2,3)"})
    void colorsThatAreNotSixDigitHexAreRefused(String color) {
        assertThatThrownBy(() -> service.change(kit.server(), OWNER, 0, withPrimary(color)))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                error -> assertThat(error.getMachineCode()).isEqualTo(PublicThemeValues.COLOR_INVALID_CODE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "//evil.example/a.png", "/a.png\") , url(\"x", "https://user@example.com/a.png",
        "data:image/png;base64,AAAA", "/a b.png", "ftp://example.com/a.png", "http://cdn.example.com/bg.png"})
    void unsafeBackgroundImagesAreRefused(String url) {
        assertThatThrownBy(() -> service.change(kit.server(), OWNER, 0, withBackgroundImage(url)))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                error -> assertThat(error.getMachineCode()).isEqualTo(PublicThemeValues.BACKGROUND_IMAGE_INVALID_CODE));
    }

    @Test
    void aBackgroundImageAddressOverItsLimitIsRefused() {
        String prefix = "https://cdn.example.com/";
        String fits = prefix + "a".repeat(PublicThemeValues.MAX_IMAGE_URL_LENGTH - prefix.length());

        assertThatThrownBy(() -> service.change(kit.server(), OWNER, 0, withBackgroundImage(fits + "a")))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                error -> assertThat(error.getMachineCode()).isEqualTo(PublicThemeValues.BACKGROUND_IMAGE_INVALID_CODE));
        assertThat(service.change(kit.server(), OWNER, 0, withBackgroundImage(fits)).data().backgroundImageUrl()).isEqualTo(fits);
    }

    @ParameterizedTest
    @ValueSource(strings = {UPLOADED, "https://cdn.example.com/bg.webp", "http://minio.local:9000/bucket/bg.png"})
    void uploadedAndHttpsBackgroundImagesAreAccepted(String url) {
        assertThat(service.change(kit.server(), OWNER, 0, withBackgroundImage(url)).data().backgroundImageUrl()).isEqualTo(url);
    }

    @Test
    void anHttpBackgroundOnAMixedCaseStorageHostIsAccepted() {
        StorageProperties.S3 s3 = new StorageProperties.S3("http://MinIO.Lan:9000", "eu", "bucket", "key", "secret", null);
        PublicThemeService mixedCaseStorage = new PublicThemeService(kit.documents(), kit.unitOfWork(), audits.auditor(),
            () -> S3Origins.of(s3), MEDIA_LINKS);
        String url = s3.publicBaseUrl() + "/modl_instance/theme_background/a.png";

        assertThat(mixedCaseStorage.change(kit.server(), OWNER, 0, withBackgroundImage(url)).data().backgroundImageUrl())
            .isEqualTo(url);
    }

    private static PublicSiteTheme withPrimary(String color) {
        return new PublicSiteTheme(color, "", "", "", ThemeFont.SYSTEM, ThemeRadius.MEDIUM, ThemeColorScheme.SYSTEM);
    }

    private static PublicSiteTheme withBackgroundImage(String url) {
        return new PublicSiteTheme("", "", "", url, ThemeFont.SYSTEM, ThemeRadius.MEDIUM, ThemeColorScheme.SYSTEM);
    }
}
