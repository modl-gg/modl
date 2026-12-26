package gg.modl.backend.replay.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.network.FeatureSettingsChanged;
import gg.modl.backend.network.FeatureSettingsContributor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.FieldChanges;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import gg.modl.minecraft.replay.settings.ReplayAnticheatName;
import gg.modl.minecraft.replay.settings.ReplayNumberSetting;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReplaySettingsService implements FeatureSettingsContributor {
    private static final FieldChanges<ReplaySettings> CHANGES = FieldChanges.<ReplaySettings>summarizedAs("Changed replay settings: ")
        .compare("replays", ReplaySettings::enabled)
        .compare("record every player", ReplaySettings::recordEveryPlayer)
        .compare("record at anticheat flags", ReplaySettings::recordOnAnticheatFlag)
        .compare("anticheat integration", ReplaySettings::anticheatIntegration)
        .compare("history window", ReplaySettings::windowSeconds)
        .compare("radius", ReplaySettings::radiusBlocks)
        .compare("memory budget", ReplaySettings::memoryBudgetMb)
        .compare("anticheat name", ReplaySettings::anticheatName)
        .build();

    private final ReplaySettingsStore store;
    private final PanelActionAuditor auditor;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final ScheduledDatabaseJobs jobs;

    public VersionedSettings<ReplaySettings> view() {
        return store.versioned();
    }

    public VersionedSettings<ReplaySettings> update(Server server, @Nullable String actorEmail, long expectedVersion,
                                                    ReplaySettings requested) {
        requireValid(requested);
        long chosenAt = clock.millis();
        VersionedSettings<ReplaySettings> saved = store.updateExpecting(expectedVersion, current -> requested.chosenAt(chosenAt),
            write -> CHANGES.summary(write.before(), write.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary)));
        events.publishEvent(new FeatureSettingsChanged(ReplaySettingsProtos.toFeatureSettings(saved)));
        return saved;
    }

    @Override
    public void contribute(FeatureSettingsEvent.Builder settings) {
        VersionedSettings<ReplaySettings> current = store.versioned();
        settings.setReplays(ReplaySettingsProtos.toProto(current.data())).setVersion(current.version());
    }

    @EventListener(InstanceCommittedEvent.class)
    public void loadOnCommit() {
        jobs.run("Loading the replay settings", store::versioned);
    }

    private static void requireValid(ReplaySettings requested) {
        requireAccepted(ReplayNumberSetting.WINDOW_SECONDS, requested.windowSeconds(), "The history window", "seconds");
        requireAccepted(ReplayNumberSetting.RADIUS_BLOCKS, requested.radiusBlocks(), "The radius", "blocks");
        requireAccepted(ReplayNumberSetting.MEMORY_BUDGET_MB, requested.memoryBudgetMb(), "The memory budget", "MB");
        if (!ReplayAnticheatName.accepts(requested.anticheatName())) {
            throw new ValidationException("The anticheat name must have 1 to " + ReplayAnticheatName.MAX_LENGTH + " characters");
        }
    }

    private static void requireAccepted(ReplayNumberSetting setting, int value, String subject, String unit) {
        if (!setting.accepts(value)) {
            throw new ValidationException(subject + " must be between " + setting.min() + " and " + setting.max() + " " + unit);
        }
    }
}
