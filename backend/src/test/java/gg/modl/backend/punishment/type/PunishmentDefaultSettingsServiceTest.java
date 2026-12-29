package gg.modl.backend.punishment.type;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.realtime.dispatch.RealtimeOutboundEvent;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentDefaultSettingsServiceTest {
    private static final String ACTOR = "owner@example.com";
    private static final PunishmentDefaultSettings SILENT = new PunishmentDefaultSettings(true);

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private PunishmentDefaultSettingsService service;
    private CommittedAudits audits;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new PunishmentDefaultSettingsService(kit.documents(), kit.unitOfWork(), kit.timestamps(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void punishmentsArePublicUntilTheOwnerTurnsTheSettingOn() {
        assertThat(service.silentByDefault()).isFalse();

        VersionedSettings<PunishmentDefaultSettings> saved = service.replace(kit.server(), ACTOR, 0, SILENT);

        assertThat(saved.data().silent()).isTrue();
        assertThat(service.silentByDefault()).isTrue();
        assertThat(service.versioned().version()).isEqualTo(saved.version());
    }

    @Test
    void aStaleReplacementLeavesTheStoredSetting() {
        service.replace(kit.server(), ACTOR, 0, SILENT);

        assertThatThrownBy(() -> service.replace(kit.server(), ACTOR, 0, PunishmentDefaultSettings.ANNOUNCED))
            .isInstanceOf(StaleClientVersionException.class);
        assertThat(service.silentByDefault()).isTrue();
    }

    @Test
    void onlyAChangeIsRecordedAndSentToTheServers() {
        VersionedSettings<PunishmentDefaultSettings> on = service.replace(kit.server(), ACTOR, 0, SILENT);
        VersionedSettings<PunishmentDefaultSettings> same = service.replace(kit.server(), ACTOR, on.version(), SILENT);

        verify(kit.dispatcher(), times(1)).publish(any(RealtimeOutboundEvent.class));
        assertThat(kit.server().getPunishmentTypesUpdatedAt()).isNotNull();

        service.replace(kit.server(), ACTOR, same.version(), PunishmentDefaultSettings.ANNOUNCED);

        verify(kit.dispatcher(), times(2)).publish(any(RealtimeOutboundEvent.class));
        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(ACTOR, "Made punishments silent by default"),
            new CommittedAudits.Entry(ACTOR, "Made punishments public by default"));
    }
}
