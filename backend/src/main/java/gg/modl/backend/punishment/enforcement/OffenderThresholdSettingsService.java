package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.FieldChanges;
import gg.modl.backend.settings.service.SettingsCache;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import java.time.Clock;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class OffenderThresholdSettingsService {
    public static final String THRESHOLDS_INVALID = "STATUS_THRESHOLDS_INVALID";

    private static final int MIN_THRESHOLD = 0;
    private static final int MAX_THRESHOLD = 10_000;
    private static final int MIN_POINT_EXPIRY_MONTHS = 1;
    private static final int MAX_POINT_EXPIRY_MONTHS = 60;

    private static final FieldChanges<OffenderThresholdSettings> CHANGES =
        FieldChanges.<OffenderThresholdSettings>summarizedAs("Changed the offender thresholds: ")
            .compare("social", OffenderThresholdSettings::getSocial)
            .compare("gameplay", OffenderThresholdSettings::getGameplay)
            .build();

    private final VersionedSettingsSupport<OffenderThresholdSettings> support;
    private final UnitOfWork unitOfWork;
    private final SettingsCache<OffenderThresholdSettings> thresholdCache;
    private final PanelActionAuditor auditor;

    public OffenderThresholdSettingsService(SettingsDocumentService settingsDocumentService, UnitOfWork unitOfWork, Clock clock,
                                            PanelActionAuditor auditor) {
        this.auditor = auditor;
        this.unitOfWork = unitOfWork;
        this.thresholdCache = new SettingsCache<>(clock);
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.STATUS_THRESHOLDS, this::mapToThresholdSettings,
            data -> codec().decodeForWrite(data));
    }

    public OffenderThresholdSettings getThresholdSettings(Server server) {
        return thresholdCache.get(() -> support.get(server));
    }

    public VersionedSettings<OffenderThresholdSettings> getThresholdSettingsState(Server server) {
        return support.state(server);
    }

    public VersionedSettings<OffenderThresholdSettings> replaceThresholdSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        OffenderThresholdSettings settings
    ) {
        OffenderThresholdSettings replacement =
            new OffenderThresholdSettings(accepted(settings.getSocial()), accepted(settings.getGameplay()));
        return support.change(server, expectedVersion, current -> codec().encode(replacement), write -> {
            unitOfWork.afterCommit(thresholdCache::invalidate);
            CHANGES.summary(write.before(), write.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary));
        }).after();
    }

    private OffenderThresholdSettings mapToThresholdSettings(Map<String, Object> data) {
        return normalizeSettings(codec().decode(data));
    }

    private SettingsCodec<OffenderThresholdSettings> codec() {
        return SettingsCodec.withoutDefaults(OffenderThresholdSettings.class, OffenderThresholdSettings::defaults);
    }

    private OffenderThresholdSettings normalizeSettings(OffenderThresholdSettings normalized) {
        if (normalized.getSocial() == null) {
            normalized.setSocial(OffenderThresholdSettings.defaults().getSocial());
        }
        if (normalized.getGameplay() == null) {
            normalized.setGameplay(OffenderThresholdSettings.defaults().getGameplay());
        }

        normalized.setSocial(sanitizeCategoryThresholds(normalized.getSocial()));
        normalized.setGameplay(sanitizeCategoryThresholds(normalized.getGameplay()));
        return normalized;
    }

    private OffenderThresholdSettings.CategoryThresholds sanitizeCategoryThresholds(
        OffenderThresholdSettings.CategoryThresholds thresholds
    ) {
        int medium = sanitizeThresholdValue(thresholds.getMedium());
        int habitual = sanitizeThresholdValue(thresholds.getHabitual());
        int pointExpiryMonths = sanitizePointExpiryMonths(thresholds.getPointExpiryMonths());
        if (habitual < medium) {
            habitual = medium;
        }
        return new OffenderThresholdSettings.CategoryThresholds(medium, habitual, pointExpiryMonths);
    }

    private static OffenderThresholdSettings.CategoryThresholds accepted(
        OffenderThresholdSettings.@Nullable CategoryThresholds thresholds
    ) {
        if (thresholds == null
            || !withinRange(thresholds.getMedium(), MIN_THRESHOLD, MAX_THRESHOLD)
            || !withinRange(thresholds.getHabitual(), thresholds.getMedium(), MAX_THRESHOLD)
            || !withinRange(thresholds.getPointExpiryMonths(), MIN_POINT_EXPIRY_MONTHS, MAX_POINT_EXPIRY_MONTHS)) {
            throw new ValidationException(
                "Offender thresholds need medium from " + MIN_THRESHOLD + " to " + MAX_THRESHOLD
                    + " points, habitual at or above medium, and a point expiry from "
                    + MIN_POINT_EXPIRY_MONTHS + " to " + MAX_POINT_EXPIRY_MONTHS + " months",
                THRESHOLDS_INVALID);
        }
        return thresholds;
    }

    private static boolean withinRange(int value, int min, int max) {
        return value >= min && value <= max;
    }

    private int sanitizeThresholdValue(int value) {
        return Math.max(MIN_THRESHOLD, Math.min(MAX_THRESHOLD, value));
    }

    private int sanitizePointExpiryMonths(int value) {
        return Math.max(MIN_POINT_EXPIRY_MONTHS, Math.min(MAX_POINT_EXPIRY_MONTHS, value));
    }
}
