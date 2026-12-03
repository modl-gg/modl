package gg.modl.backend.ai.catalog;

import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.model.AiModelNotice;
import gg.modl.backend.database.DatabaseUnavailableException;
import gg.modl.backend.infrastructure.scheduling.InstanceReadiness;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AiModelRetirementCheck {
    static final Duration RECHECK_AFTER = Duration.ofHours(24);

    private final AiConnections connections;
    private final AiModelCatalogService catalog;
    private final AIModerationSettingsService moderationSettings;
    private final InstanceContext instanceContext;
    private final InstanceReadiness readiness;
    private final Clock clock;
    private final AtomicReference<Checked> latest = new AtomicReference<>();

    @Scheduled(initialDelayString = "PT10M", fixedDelayString = "PT1H")
    public void check() {
        if (!readiness.committed()) {
            return;
        }
        Optional<AiConnection> ready = connectionUnderReview();
        if (ready.isEmpty()) {
            return;
        }
        AiConnection connection = ready.get();
        Instant now = clock.instant();
        if (checkedRecently(connection, now)) {
            return;
        }
        AiModelCatalog listed = catalog.list(connection, true);
        if (listed.failure() != null) {
            return;
        }
        latest.set(new Checked(connection.fingerprint(), noticeFor(connection, listed), now));
    }

    private Optional<AiConnection> connectionUnderReview() {
        try {
            Optional<AiConnection> ready = connections.state().ready();
            if (ready.isEmpty() || !moderationSettings.getAIModerationSettings(instanceContext.instance()).isEnableAIReview()) {
                return Optional.empty();
            }
            return ready;
        } catch (DatabaseUnavailableException e) {
            log.debug("Skipped the AI model retirement check while the database is unavailable", e);
            return Optional.empty();
        }
    }

    private boolean checkedRecently(AiConnection connection, Instant now) {
        Checked checked = latest.get();
        return checked != null && checked.fingerprint().equals(connection.fingerprint())
            && now.isBefore(checked.checkedAt().plus(RECHECK_AFTER));
    }

    public Optional<AiModelNotice> notice() {
        Checked checked = latest.get();
        if (checked == null) {
            return Optional.empty();
        }
        return connections.state().connection()
            .filter(connection -> connection.fingerprint().equals(checked.fingerprint()))
            .flatMap(connection -> Optional.ofNullable(checked.notice()));
    }

    static @Nullable AiModelNotice noticeFor(AiConnection connection, AiModelCatalog listed) {
        Optional<AiModelInfo> model = listed.models().stream().filter(candidate -> candidate.id().equals(connection.model())).findFirst();
        if (model.isEmpty()) {
            return listed.complete() && !listed.models().isEmpty() ? new AiModelNotice(AiModelNotice.Warning.NOT_LISTED, null) : null;
        }
        if (model.get().deprecated()) {
            return new AiModelNotice(AiModelNotice.Warning.DEPRECATED, model.get().retiresAt());
        }
        if (model.get().retiresAt() != null) {
            return new AiModelNotice(AiModelNotice.Warning.RETIRING, model.get().retiresAt());
        }
        return null;
    }

    private record Checked(String fingerprint, @Nullable AiModelNotice notice, Instant checkedAt) {
    }
}
