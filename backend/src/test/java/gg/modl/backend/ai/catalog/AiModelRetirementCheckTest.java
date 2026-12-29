package gg.modl.backend.ai.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.model.AiModelNotice;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.infrastructure.scheduling.InstanceReadiness;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AiModelRetirementCheckTest {
    private static final AiConnection CONNECTION = AiModelCatalogServiceTest.connection("key");
    private static final Instant RETIRES = Instant.parse("2027-02-01T00:00:00Z");

    @Test
    void aDeprecatedModelIsReported() {
        assertThat(notice(catalog(true, model("m1", true, null), model("m2", false, null))).warning())
            .isEqualTo(AiModelNotice.Warning.DEPRECATED);
    }

    @Test
    void aRetirementDateIsReported() {
        AiModelNotice notice = notice(catalog(true, model("m1", false, RETIRES)));

        assertThat(notice.warning()).isEqualTo(AiModelNotice.Warning.RETIRING);
        assertThat(notice.retiresAt()).isEqualTo(RETIRES);
    }

    @Test
    void aMissingModelIsReportedOnlyFromACompleteNonEmptyList() {
        assertThat(notice(catalog(true, model("other", false, null))).warning()).isEqualTo(AiModelNotice.Warning.NOT_LISTED);
        assertThat(notice(catalog(false, model("other", false, null)))).isNull();
        assertThat(notice(catalog(true))).isNull();
    }

    @Test
    void aModelSetWithItsPrefixIsStillListed() {
        AiConnection prefixed = new AiConnection(CONNECTION.provider(), CONNECTION.baseUrl(), CONNECTION.apiKey(), "models/m1", null);

        assertThat(AiModelRetirementCheck.noticeFor(prefixed, catalog(true, model("m1", false, null)))).isNull();
        assertThat(AiModelRetirementCheck.noticeFor(prefixed, catalog(true, model("m10", false, null))))
            .extracting(AiModelNotice::warning).isEqualTo(AiModelNotice.Warning.NOT_LISTED);
    }

    @Test
    void aHealthyModelHasNoNotice() {
        assertThat(notice(catalog(true, model("m1", false, null)))).isNull();
    }

    @Test
    void nothingIsCheckedBeforeTheStartHasCommitted() {
        Scheduled scheduled = new Scheduled(false);

        scheduled.check.check();

        verifyNoInteractions(scheduled.catalog, scheduled.connections, scheduled.settings);
    }

    @Test
    void anUnavailableDatabaseSkipsTheCheck() {
        Scheduled scheduled = new Scheduled(true);
        when(scheduled.connections.state()).thenThrow(new DatabaseUnavailableException(DatabaseUnavailableException.Reason.SHUTTING_DOWN));

        scheduled.check.check();

        verifyNoInteractions(scheduled.catalog);
    }

    @Test
    void theCatalogIsAskedOnceADayUnlessTheConnectionChanges() {
        Scheduled scheduled = new Scheduled(true);
        scheduled.connect(CONNECTION);

        scheduled.check.check();
        scheduled.clock.advance(Duration.ofHours(1));
        scheduled.check.check();

        verify(scheduled.catalog, times(1)).list(CONNECTION, true);
        assertThat(scheduled.check.notice()).map(AiModelNotice::warning).contains(AiModelNotice.Warning.DEPRECATED);

        AiConnection replaced = AiModelCatalogServiceTest.connection("other-key");
        scheduled.connect(replaced);
        scheduled.check.check();
        verify(scheduled.catalog, times(1)).list(replaced, true);

        scheduled.clock.advance(AiModelRetirementCheck.RECHECK_AFTER);
        scheduled.check.check();
        verify(scheduled.catalog, times(2)).list(replaced, true);
    }

    private static final class Scheduled {
        private final AiConnections connections = mock(AiConnections.class);
        private final AiModelCatalogService catalog = mock(AiModelCatalogService.class);
        private final AIModerationSettingsService settings = mock(AIModerationSettingsService.class);
        private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"));
        private final AiModelRetirementCheck check;

        private Scheduled(boolean committed) {
            InstanceReadiness readiness = () -> committed;
            check = new AiModelRetirementCheck(connections, catalog, settings, mock(InstanceContext.class), readiness, clock);
        }

        private void connect(AiConnection connection) {
            when(connections.state()).thenReturn(new AiConnectionState(AiConnectionState.Readiness.READY, connection.provider(),
                Optional.of(connection), CapabilityEnvironment.Managed.NONE, AiUsageLimits.DEFAULTS));
            when(settings.getAIModerationSettings(any())).thenReturn(AIModerationSettings.builder().enableAIReview(true).build());
            when(catalog.list(any(AiConnection.class), eq(true))).thenReturn(catalog(true, model("m1", true, null)));
        }
    }

    private static AiModelNotice notice(AiModelCatalog catalog) {
        return AiModelRetirementCheck.noticeFor(CONNECTION, catalog);
    }

    private static AiModelCatalog catalog(boolean complete, AiModelInfo... models) {
        return new AiModelCatalog(List.of(models), false, Instant.EPOCH, (AiFailureKind) null, complete);
    }

    private static AiModelInfo model(String id, boolean deprecated, Instant retiresAt) {
        return new AiModelInfo(id, null, true, deprecated, retiresAt, null, null);
    }
}
