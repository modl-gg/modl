package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.InstanceService;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.instance.PublicUrlChangedEvent;
import gg.modl.backend.instance.ServerNames;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GeneralSettingsServiceTest {
    private static final String ACTOR = "owner@example.com";
    private static final String SETTINGS_TYPE = "general";
    private static final String PANEL = "https://panel.example.com";
    private static final String ICON_KEY = "modl_instance/icons_panel/panel.png";

    @TempDir
    Path dataDirectory;

    private final ObjectStorage objectStorage = mock(ObjectStorage.class);
    private InstanceTestKit kit;
    private GeneralSettingsService service;
    private CommittedAudits audits;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        service = service(null, null);
        audits = CommittedAudits.in(kit.unitOfWork());
        kit.store(SETTINGS_TYPE, Map.of("panelIconUrl", "https://cdn.example/panel.png"));
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void storedIconLinksAreServedThroughTheStorageRoute() {
        when(objectStorage.keyFromPublicUrl("https://cdn.example/panel.png")).thenReturn(Optional.of(ICON_KEY));

        assertThat(service.getGeneralSettings(kit.server()).getPanelIconUrl()).isEqualTo("/v1/storage/objects/" + ICON_KEY);
    }

    @Test
    void responsesExposeTheEffectivePanelUrlAndWhetherConfigManagesIt() {
        GeneralSettings settings = service(PANEL, null).getGeneralSettings(kit.server());

        assertThat(settings.getPublicUrl()).isEqualTo(PANEL);
        assertThat(settings.isPublicUrlManagedByConfig()).isTrue();
    }

    @Test
    void anInvalidPanelUrlIsRejectedBeforeAnythingIsSaved() {
        GeneralSettings patch = GeneralSettings.builder().serverDisplayName("Renamed").publicUrl(PANEL + "/path").build();

        assertThatThrownBy(() -> patch(service, patch)).isInstanceOf(ValidationException.class);
        assertNothingSaved();
    }

    @Test
    void aConfigManagedPanelUrlCannotBeChangedFromThePanel() {
        GeneralSettings patch = GeneralSettings.builder().publicUrl("https://other.example.com").build();

        assertThatThrownBy(() -> patch(service(PANEL, null), patch)).isInstanceOfSatisfying(ConflictException.class,
            refusal -> assertThat(refusal.getMachineCode()).isEqualTo(GeneralSettingsService.PUBLIC_URL_MANAGED_CODE));
        assertNothingSaved();
    }

    @Test
    void resubmittingTheConfigManagedPanelUrlSavesTheOtherFields() {
        GeneralSettings patch = GeneralSettings.builder().serverDisplayName("Renamed").publicUrl("HTTPS://panel.example.com/").build();

        patch(service(PANEL, null), patch);

        assertThat(storedInstance().getServerName()).isEqualTo("Renamed");
        assertThat(storedInstance().getPublicUrl()).isNull();
    }

    @Test
    void aNewPanelUrlIsStoredAsANormalizedOriginAndAnnouncedOnce() {
        GeneralSettings patch = GeneralSettings.builder().publicUrl("HTTPS://New.Example.com:443/").build();

        VersionedSettings<GeneralSettings> saved = patch(service, patch);

        assertThat(storedInstance().getPublicUrl()).isEqualTo("https://new.example.com");
        assertThat(saved.data().getPublicUrl()).isEqualTo("https://new.example.com");
        verify(kit.events(), times(1)).publishEvent(new PublicUrlChangedEvent("https://new.example.com"));
    }

    @Test
    void theNameLivesOnlyOnTheInstanceRow() {
        kit.store(SETTINGS_TYPE, Map.of("serverDisplayName", "Stale", "panelIconUrl", "https://cdn.example/panel.png"));

        GeneralSettings settings = service.getGeneralSettings(kit.server());

        assertThat(settings.getServerDisplayName()).isEqualTo(InstanceTestKit.SERVER_NAME);
        assertThat(settings.getPanelIconUrl()).isEqualTo("https://cdn.example/panel.png");
    }

    @Test
    void aNewNameRenamesTheInstanceWithoutStoringItInTheSettingsRow() {
        VersionedSettings<GeneralSettings> saved =
            patch(service, GeneralSettings.builder().serverDisplayName("  Block Party  ").defaultLanguage("de").build());

        assertThat(saved.data().getServerDisplayName()).isEqualTo("Block Party");
        assertThat(kit.server().getServerName()).isEqualTo("Block Party");
        assertThat(kit.stored(SETTINGS_TYPE)).containsEntry("defaultLanguage", "de").doesNotContainKey("serverDisplayName");
    }

    @Test
    void aStaleVersionChangesNeitherTheSettingsNorTheIdentity() {
        GeneralSettings patch = GeneralSettings.builder().serverDisplayName("Renamed").publicUrl(PANEL).build();

        assertThatThrownBy(() -> updater(service).patchGeneralSettings(kit.server(), ACTOR, 0, patch))
            .isInstanceOf(StaleClientVersionException.class);
        assertNothingSaved();
    }

    @Test
    void aFailedIdentityWriteRollsBackTheSettingsChange() {
        InstanceService failing = mock(InstanceService.class);
        when(failing.changePublicUrl(PANEL)).thenThrow(new IllegalStateException("instance row unavailable"));
        GeneralSettingsService failingService = new GeneralSettingsService(kit.documents(), kit.unitOfWork(),
            kit.publicUrls(InstanceTestKit.unconfigured()), failing, InstanceTestKit.unconfigured(), new StoredMediaLinks(objectStorage));
        GeneralSettings patch = GeneralSettings.builder().defaultLanguage("de").publicUrl(PANEL).build();

        assertThatThrownBy(() -> patch(failingService, patch)).isInstanceOf(IllegalStateException.class);
        assertNothingSaved();
        assertThat(audits.entries()).isEmpty();
    }

    @Test
    void responsesExposeWhetherConfigManagesTheServerName() {
        assertThat(service.getGeneralSettings(kit.server()).isServerNameManaged()).isFalse();
        assertThat(service(null, "Server").getGeneralSettings(kit.server()).isServerNameManaged()).isTrue();
    }

    @Test
    void aConfigManagedServerNameCannotBeChangedFromThePanel() {
        GeneralSettings patch = GeneralSettings.builder().serverDisplayName("Block Party").build();

        assertThatThrownBy(() -> patch(service(null, "Server"), patch)).isInstanceOfSatisfying(ConflictException.class,
            refusal -> assertThat(refusal.getMachineCode()).isEqualTo(GeneralSettingsService.SERVER_NAME_MANAGED_CODE));
        assertNothingSaved();
    }

    @Test
    void resubmittingTheConfigManagedServerNameSavesTheOtherFields() {
        patch(service(null, "Server"), GeneralSettings.builder().serverDisplayName(" Server ").defaultLanguage("de").build());

        assertThat(kit.stored(SETTINGS_TYPE)).containsEntry("defaultLanguage", "de");
    }

    @Test
    void aNameOverTheLimitIsRefusedInsteadOfCut() {
        String name = "🎮".repeat(ServerNames.MAX_LENGTH + 1);

        assertThatThrownBy(() -> patch(service, GeneralSettings.builder().serverDisplayName(name).build()))
            .isInstanceOfSatisfying(ValidationException.class,
                refusal -> assertThat(refusal.getMachineCode()).isEqualTo("INVALID_ARGUMENT"));
        assertNothingSaved();
    }

    @Test
    void aNameIsMeasuredBeforeItIsTrimmedLikeTheRequestRule() {
        String name = " " + "🎮".repeat(ServerNames.MAX_LENGTH) + " ";

        assertThatThrownBy(() -> patch(service, GeneralSettings.builder().serverDisplayName(name).build()))
            .isInstanceOfSatisfying(ValidationException.class,
                refusal -> assertThat(refusal.getMachineCode()).isEqualTo("INVALID_ARGUMENT"));
        assertNothingSaved();
    }

    @Test
    void aNameAtTheLimitIsStoredTrimmed() {
        String name = "🎮".repeat(ServerNames.MAX_LENGTH - 2);

        patch(service, GeneralSettings.builder().serverDisplayName(" " + name + " ").build());

        assertThat(storedInstance().getServerName()).isEqualTo(name);
    }

    @Test
    void aBlankNameIsRejectedBeforeAnythingIsSaved() {
        assertThatThrownBy(() -> patch(service, GeneralSettings.builder().serverDisplayName(" ").build()))
            .isInstanceOf(ValidationException.class);
        assertNothingSaved();
    }

    @Test
    void anIconUrlOverTheLimitIsRefusedInsteadOfCut() {
        String tooLong = "https://cdn.example/" + "a".repeat(2049 - "https://cdn.example/".length());

        assertThatThrownBy(() -> patch(service, GeneralSettings.builder().panelIconUrl(tooLong).defaultLanguage("en").build()))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(GeneralSettingsService.ICON_URL_TOO_LONG_CODE));
        assertNothingSaved();
        assertThat(kit.stored(SETTINGS_TYPE)).containsEntry("panelIconUrl", "https://cdn.example/panel.png");
    }

    @Test
    void anIconUrlAtTheLimitIsStoredWhole() {
        String atLimit = "https://cdn.example/" + "a".repeat(2048 - "https://cdn.example/".length());

        patch(service, GeneralSettings.builder().homepageIconUrl(" " + atLimit + " ").build());

        assertThat(kit.stored(SETTINGS_TYPE)).containsEntry("homepageIconUrl", atLimit);
    }

    @Test
    void anIconUrlWithAstralCharactersAtTheLimitIsReturnedAsSaved() {
        String prefix = "https://cdn.example/";
        String atLimit = prefix + "😀".repeat(2048 - prefix.length());

        patch(service, GeneralSettings.builder().homepageIconUrl(atLimit).build());

        assertThat(service.getGeneralSettings(kit.server()).getHomepageIconUrl()).isEqualTo(atLimit);
    }

    @Test
    void anUnchangedNameKeepsTheVersion() {
        VersionedSettings<GeneralSettings> saved = patch(service, GeneralSettings.builder().serverDisplayName("Server").build());

        assertThat(saved.version()).isEqualTo(1);
    }

    @Test
    void aNewPanelUrlAloneGivesTheSettingsANewVersion() {
        VersionedSettings<GeneralSettings> saved = patch(service, GeneralSettings.builder().publicUrl(PANEL).build());

        assertThat(saved.version()).isEqualTo(2);
        assertThat(kit.version(SETTINGS_TYPE)).isEqualTo(2);
    }

    @Test
    void aNewNameAloneGivesTheSettingsANewVersion() {
        VersionedSettings<GeneralSettings> saved = patch(service, GeneralSettings.builder().serverDisplayName("Block Party").build());

        assertThat(saved.version()).isEqualTo(2);
    }

    @Test
    void aSecondPanelUrlSaveFromTheSameVersionIsRefusedAndKeepsTheFirst() {
        patch(service, GeneralSettings.builder().publicUrl("https://panel-a.example.com").build());

        assertThatThrownBy(() -> patch(service, GeneralSettings.builder().publicUrl("https://panel-b.example.com").build()))
            .isInstanceOfSatisfying(StaleClientVersionException.class,
                stale -> assertThat(stale.currentVersion()).isEqualTo(2));
        assertThat(storedInstance().getPublicUrl()).isEqualTo("https://panel-a.example.com");
    }

    @Test
    void aSecondRenameFromTheSameVersionIsRefusedAndKeepsTheFirst() {
        patch(service, GeneralSettings.builder().serverDisplayName("First").build());

        assertThatThrownBy(() -> patch(service, GeneralSettings.builder().serverDisplayName("Second").build()))
            .isInstanceOf(StaleClientVersionException.class);
        assertThat(storedInstance().getServerName()).isEqualTo("First");
    }

    @Test
    void anUnchangedPanelUrlKeepsTheVersion() {
        patch(service, GeneralSettings.builder().publicUrl(PANEL).build());

        VersionedSettings<GeneralSettings> resubmitted =
            updater(service).patchGeneralSettings(kit.server(), ACTOR, 2, GeneralSettings.builder().publicUrl(PANEL + "/").build());

        assertThat(resubmitted.version()).isEqualTo(2);
    }

    @Test
    void aSaveRecordsTheNamesOfTheChangedFields() {
        patch(service, GeneralSettings.builder()
            .serverDisplayName("Block Party").publicUrl(PANEL).panelIconUrl("https://cdn.example/panel.png").defaultLanguage("de").build());

        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(ACTOR, "Changed the general settings: server name, panel URL, default language"));
    }

    @Test
    void aSaveThatChangesNothingRecordsNothing() {
        patch(service, GeneralSettings.builder()
            .serverDisplayName(InstanceTestKit.SERVER_NAME).panelIconUrl("https://cdn.example/panel.png").build());

        assertThat(audits.entries()).isEmpty();
    }

    private void assertNothingSaved() {
        assertThat(kit.version(SETTINGS_TYPE)).isEqualTo(1);
        assertThat(kit.stored(SETTINGS_TYPE)).doesNotContainKey("defaultLanguage");
        assertThat(storedInstance().getServerName()).isEqualTo(InstanceTestKit.SERVER_NAME);
        assertThat(storedInstance().getPublicUrl()).isNull();
        verify(kit.events(), never()).publishEvent(any(PublicUrlChangedEvent.class));
    }

    private Server storedInstance() {
        return kit.instanceRepository().find().orElseThrow();
    }

    private VersionedSettings<GeneralSettings> patch(GeneralSettingsService target, GeneralSettings patch) {
        return updater(target).patchGeneralSettings(kit.server(), ACTOR, 1, patch);
    }

    private GeneralSettingsUpdater updater(GeneralSettingsService target) {
        return new GeneralSettingsUpdater(target, audits.auditor());
    }

    private GeneralSettingsService service(String configuredUrl, String configuredName) {
        InstanceProperties properties = new InstanceProperties(configuredUrl, null, configuredName, null, null, null);
        return new GeneralSettingsService(
            kit.documents(), kit.unitOfWork(), kit.publicUrls(properties), kit.instanceService(properties), properties,
            new StoredMediaLinks(objectStorage));
    }
}
