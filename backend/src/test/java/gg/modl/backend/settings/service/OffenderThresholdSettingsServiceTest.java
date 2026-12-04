package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.data.OffenderThresholdSettings;
import gg.modl.backend.settings.data.OffenderThresholdSettings.CategoryThresholds;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OffenderThresholdSettingsServiceTest {
    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private OffenderThresholdSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        service = new OffenderThresholdSettingsService(kit.documents(), kit.unitOfWork(), kit.clock());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aCommittedReplacementReplacesBothCategoriesAndTheCachedValue() {
        VersionedSettings<OffenderThresholdSettings> stored =
            service.replaceThresholdSettings(kit.server(), 0, thresholds(new CategoryThresholds(4, 8, 12), new CategoryThresholds(6, 12, 18)));
        service.getThresholdSettings(kit.server());

        service.replaceThresholdSettings(kit.server(), stored.version(),
            thresholds(new CategoryThresholds(7, 14, 9), new CategoryThresholds(3, 21, 30)));

        OffenderThresholdSettings after = service.getThresholdSettings(kit.server());
        assertThat(after.getSocial()).isEqualTo(new CategoryThresholds(7, 14, 9));
        assertThat(after.getGameplay()).isEqualTo(new CategoryThresholds(3, 21, 30));
    }

    @Test
    void thresholdsOutOfOrderOrOutOfRangeAreRefusedAndNothingIsStored() {
        VersionedSettings<OffenderThresholdSettings> stored =
            service.replaceThresholdSettings(kit.server(), 0, thresholds(new CategoryThresholds(7, 14, 12), new CategoryThresholds(5, 10, 24)));

        for (CategoryThresholds refused : new CategoryThresholds[] {
            new CategoryThresholds(9, 8, 12),
            new CategoryThresholds(-1, 8, 12),
            new CategoryThresholds(4, 10_001, 12),
            new CategoryThresholds(4, 8, 0),
            new CategoryThresholds(4, 8, 61),
        }) {
            assertThatThrownBy(() -> service.replaceThresholdSettings(kit.server(), stored.version(),
                thresholds(refused, new CategoryThresholds(5, 10, 24))))
                .as(refused.toString())
                .isInstanceOfSatisfying(ValidationException.class,
                    invalid -> assertThat(invalid.getMachineCode()).isEqualTo(OffenderThresholdSettingsService.THRESHOLDS_INVALID));
            assertThatThrownBy(() -> service.replaceThresholdSettings(kit.server(), stored.version(),
                thresholds(new CategoryThresholds(5, 10, 24), refused)))
                .as(refused.toString())
                .isInstanceOf(ValidationException.class);
        }
        assertThat(service.getThresholdSettings(kit.server()).getSocial()).isEqualTo(new CategoryThresholds(7, 14, 12));
        assertThat(service.getThresholdSettingsState(kit.server()).version()).isEqualTo(stored.version());
    }

    @Test
    void equalMediumAndHabitualAndTheRangeBoundsAreAccepted() {
        VersionedSettings<OffenderThresholdSettings> saved = service.replaceThresholdSettings(kit.server(), 0,
            thresholds(new CategoryThresholds(9, 9, 1), new CategoryThresholds(0, 10_000, 60)));

        assertThat(saved.data().getSocial()).isEqualTo(new CategoryThresholds(9, 9, 1));
        assertThat(saved.data().getGameplay()).isEqualTo(new CategoryThresholds(0, 10_000, 60));
    }

    @Test
    void aStaleReplacementLeavesTheStoredThresholds() {
        service.replaceThresholdSettings(kit.server(), 0, thresholds(new CategoryThresholds(7, 14, 12), new CategoryThresholds(5, 10, 24)));

        assertThatThrownBy(() -> service.replaceThresholdSettings(kit.server(), 0,
            thresholds(new CategoryThresholds(1, 2, 12), new CategoryThresholds(5, 10, 24))))
            .isInstanceOf(StaleClientVersionException.class);
        assertThat(service.getThresholdSettings(kit.server()).getSocial().getMedium()).isEqualTo(7);
    }

    private static OffenderThresholdSettings thresholds(CategoryThresholds social, CategoryThresholds gameplay) {
        return new OffenderThresholdSettings(social, gameplay);
    }
}
