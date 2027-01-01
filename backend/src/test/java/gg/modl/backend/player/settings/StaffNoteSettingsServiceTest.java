package gg.modl.backend.player.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StaffNoteSettingsServiceTest {
    private static final String ACTOR = "admin@example.com";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private StaffNoteSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new StaffNoteSettingsService(kit.documents(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aNewServerAllowsTwentyAMinuteAndShowsFiveOnJoin() {
        assertThat(service.state(kit.server()).data()).isEqualTo(new StaffNoteSettings(20, 5));
    }

    @Test
    void aChangeKeepsTheOtherLimitAndIsAuditedOnce() {
        service.patch(kit.server(), ACTOR, 0, 40, null);
        VersionedSettings<StaffNoteSettings> settings = service.patch(kit.server(), ACTOR, 1, null, 3);

        assertThat(settings.data()).isEqualTo(new StaffNoteSettings(40, 3));
        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(ACTOR, "Changed note and warning limits: 20 a minute, 5 warnings on join"
                + " to 40 a minute, 5 warnings on join"),
            new CommittedAudits.Entry(ACTOR, "Changed note and warning limits: 40 a minute, 5 warnings on join"
                + " to 40 a minute, 3 warnings on join"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 201})
    void aLimitOutOfRangeIsRefused(int notesPerMinute) {
        assertThatThrownBy(() -> service.patch(kit.server(), ACTOR, 0, notesPerMinute, null))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffNoteSettingsService.LIMIT_INVALID));
    }

    @Test
    void aStoredValueOutOfRangeIsReadAsTheNearestAllowedOne() {
        kit.store("staffNotes", Map.of("notesPerMinute", 0, "warningsOnJoin", 900));

        assertThat(service.get(kit.server())).isEqualTo(new StaffNoteSettings(1, 50));
    }
}
