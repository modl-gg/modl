package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.LogService;
import org.springframework.stereotype.Component;

@Component
public class DemotionWatcher {
    static final String AUDIT = "Live moderation demoted %s from act to flag: %s";

    private final LiveModerationSettingsStore settings;
    private final LiveCalibration calibration;
    private final ReadinessCalculator readiness;
    private final LiveModerationNotices notices;
    private final LogService auditLog;
    private final LiveOutcomeNames names;
    private final InstanceContext instanceContext;
    private final UnitOfWork unitOfWork;

    public DemotionWatcher(LiveModerationSettingsStore settings, LiveCalibration calibration, ReadinessCalculator readiness,
                           LiveModerationNotices notices, LogService auditLog, LiveOutcomeNames names, InstanceContext instanceContext,
                           UnitOfWork unitOfWork) {
        this.settings = settings;
        this.calibration = calibration;
        this.readiness = readiness;
        this.notices = notices;
        this.auditLog = auditLog;
        this.names = names;
        this.instanceContext = instanceContext;
        this.unitOfWork = unitOfWork;
    }

    public void outcomeRecorded(String outcomeTarget) {
        LiveModerationSettings current = settings.current();
        if (!current.outcomes().acts(outcomeTarget)) {
            return;
        }
        Readiness measured = readiness.of(outcomeTarget, calibration.fingerprint(current));
        if (measured.ready()) {
            return;
        }
        String name = names.nameOf(outcomeTarget);
        String reason = LiveModerationNotices.demotionReason(measured.shortfall());
        unitOfWork.write(() -> {
            LiveModerationSettings stored = settings.current();
            if (!stored.outcomes().acts(outcomeTarget)) {
                return false;
            }
            settings.change(before -> before.withOutcomes(before.outcomes().demoted(outcomeTarget)));
            auditLog.recordStaffAction(instanceContext.instance(), AuditActor.system(), AUDIT.formatted(name, reason));
            unitOfWork.afterCommit(() -> notices.demoted(name, reason));
            return true;
        });
    }
}
