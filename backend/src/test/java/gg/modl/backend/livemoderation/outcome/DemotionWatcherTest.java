package gg.modl.backend.livemoderation.outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveOutcomeMode;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import java.util.EnumSet;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DemotionWatcherTest {
    private static final LiveModerationSettings ACTING = LiveModerationSettings.DEFAULTS.withOutcomes(new LiveOutcomePolicy(
        List.of(new LiveOutcomePolicy.OutcomeRule("4", LiveOutcomeMode.ACT, 15)), EnumSet.noneOf(LiveAlertKind.class), 50, 0.97, false));

    private final LiveModerationSettingsStore store = mock(LiveModerationSettingsStore.class);
    private final LiveCalibration calibration = mock(LiveCalibration.class);
    private final ReadinessCalculator readiness = mock(ReadinessCalculator.class);
    private final LiveModerationNotices notices = mock(LiveModerationNotices.class);
    private final LogService auditLog = mock(LogService.class);
    private final LiveOutcomeNames names = mock(LiveOutcomeNames.class);
    private final InstanceContext instance = mock(InstanceContext.class);
    private final DemotionWatcher watcher = new DemotionWatcher(store, calibration, readiness, notices, auditLog, names, instance,
        new ImmediateUnitOfWork());

    @BeforeEach
    void setUp() {
        when(store.current()).thenReturn(ACTING);
        when(calibration.fingerprint(any())).thenReturn("fingerprint");
        when(names.nameOf("4")).thenReturn("Chat Abuse");
        when(instance.instance()).thenReturn(TestServers.server("server", "owner@example.com"));
    }

    @Test
    void aDemotionNamesThePunishmentTypeAndWhyItFellBack() {
        when(readiness.of("4", "fingerprint")).thenReturn(Readiness.of("4", 60, 40));

        watcher.outcomeRecorded("4");

        ArgumentCaptor<UnaryOperator<LiveModerationSettings>> change = ArgumentCaptor.captor();
        verify(store).change(change.capture());
        assertThat(change.getValue().apply(ACTING).outcomes().acts("4")).isFalse();
        verify(auditLog).recordStaffAction(any(), any(),
            eq("Live moderation demoted Chat Abuse from act to flag: agreement fell below 90%"));
        verify(notices).demoted("Chat Abuse", "agreement fell below 90%");
    }

    @Test
    void decisionsUnderEarlierRulesDoNotCountAndTheReasonSaysSo() {
        when(readiness.of("4", "earlier-fingerprint")).thenReturn(Readiness.of("4", 60, 60));
        when(readiness.of("4", "fingerprint")).thenReturn(Readiness.of("4", 1, 1));

        watcher.outcomeRecorded("4");

        verify(notices).demoted("Chat Abuse", "fewer than 50 episodes were decided in the last 30 days with the current rules and models");
    }

    @Test
    void aReadyOutcomeKeepsActing() {
        when(readiness.of("4", "fingerprint")).thenReturn(Readiness.of("4", 60, 60));

        watcher.outcomeRecorded("4");

        verify(store, never()).change(any());
        verify(notices, never()).demoted(any(), any());
    }
}
