package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.livemoderation.budget.UsageWindowEnds;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.usage.ScreeningUsage;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class LiveScreening {
    static final Duration DEADLINE = Duration.ofSeconds(20);
    static final Duration WINDOW_BUDGET = Duration.ofSeconds(30);
    private static final int CHARACTERS_PER_TOKEN = 4;
    private static final int TOKENS_PER_ITEM = 16;

    private final ScreeningSettingsService settings;
    private final ScreeningUsage usage;
    private final ScreeningCall call;
    private final VerdictCache cache;
    private final LiveModerationNotices notices;
    private final LiveStats stats;
    private final Clock clock;

    public LiveScreening(ScreeningSettingsService settings, ScreeningUsage usage, ScreeningCall call, VerdictCache cache,
                         LiveModerationNotices notices, LiveStats stats, Clock clock) {
        this.settings = settings;
        this.usage = usage;
        this.call = call;
        this.cache = cache;
        this.notices = notices;
        this.stats = stats;
        this.clock = clock;
    }

    public ScreeningKind activeKind() {
        return usable().map(ScreeningConnection::kind).orElse(ScreeningKind.NONE);
    }

    public boolean sendsToPublicProvider() {
        return usable().isPresent() && settings.view().resolvedScope() != AiResolvedScope.LOCAL;
    }

    public boolean acknowledgementMissing() {
        return settings.state().ready().isPresent() && usable().isEmpty();
    }

    public ScreeningKind configuredKind() {
        return settings.state().ready().map(ScreeningConnection::kind).orElse(ScreeningKind.NONE);
    }

    public ScreenOutcome screen(List<ScreenItem> items) {
        Optional<ScreeningConnection> connection = usable();
        if (connection.isEmpty() || items.isEmpty()) {
            return ScreenOutcome.rulesOnly(false);
        }
        ScreeningConnection active = connection.get();
        Instant now = clock.instant();
        Map<String, ScreenScores> scores = new LinkedHashMap<>();
        List<ScreenItem> uncached = new ArrayList<>();
        for (ScreenItem item : items) {
            cache.find(cacheKey(active, item), now).ifPresentOrElse(found -> scores.put(item.subjectPlayerId(), found),
                () -> uncached.add(item));
        }
        AiDeadline window = AiDeadline.after(WINDOW_BUDGET);
        int chunkSize = Math.max(1, ScreeningCall.maxItemsPerCall(active.kind()));
        boolean limited = false;
        for (int start = 0; start < uncached.size() && !window.expired(); start += chunkSize) {
            ChunkResult result = screenChunk(active, uncached.subList(start, Math.min(uncached.size(), start + chunkSize)), now);
            scores.putAll(result.scores());
            if (result.refusal() != null) {
                limited = result.refusal() == AiFailureKind.DAILY_BUDGET;
                break;
            }
        }
        return new ScreenOutcome(active.kind(), scores, limited);
    }

    private ChunkResult screenChunk(ScreeningConnection connection, List<ScreenItem> chunk, Instant now) {
        Map<String, ScreenItem> bySubject = new LinkedHashMap<>();
        chunk.forEach(item -> bySubject.put(item.subjectPlayerId(), item));
        long lines = chunk.stream().mapToLong(item -> item.lines().size()).sum();
        long tokens = chunk.stream().mapToLong(item -> item.joined().length() / CHARACTERS_PER_TOKEN + TOKENS_PER_ITEM).sum();
        UsageGuard.Admission admission = usage.admit(new UsageUnit.ScreenedLines(lines, tokens, 1));
        if (admission.granted().isEmpty()) {
            AiFailureKind refusal = admission.refusal();
            if (refusal == AiFailureKind.DAILY_BUDGET) {
                notices.screeningLimited(nextDay(now));
            }
            return new ChunkResult(Map.of(), refusal == null ? AiFailureKind.RATE_LIMITED : refusal);
        }
        stats.add(LiveStats.Counter.SCREENED_TOKENS, tokens);
        Map<String, ScreenScores> scored = new LinkedHashMap<>();
        try (UsageGuard.Admitted admitted = admission.granted().get()) {
            try {
                Map<String, ScreenScores> fresh = call(connection, bySubject);
                admitted.succeeded();
                bySubject.forEach((subject, item) -> {
                    ScreenScores found = fresh.get(subject);
                    if (found != null) {
                        scored.put(subject, found);
                        cache.put(cacheKey(connection, item), found, now);
                    }
                });
            } catch (AiCallFailedException failed) {
                log.info("Live screening failed: kind {}", failed.failure().kind());
                admitted.failed(failed.failure().kind());
            }
        }
        return new ChunkResult(scored, null);
    }

    private Map<String, ScreenScores> call(ScreeningConnection connection, Map<String, ScreenItem> items) throws AiCallFailedException {
        AiDeadline deadline = AiDeadline.after(DEADLINE);
        Map<String, ScreenScores> scored = new LinkedHashMap<>();
        if (connection.kind() == ScreeningKind.MODERATION_API) {
            List<String> subjects = List.copyOf(items.keySet());
            List<Map<String, Double>> results = call.moderate(connection, items.values().stream().map(ScreenItem::joined).toList(),
                deadline);
            for (int index = 0; index < subjects.size(); index++) {
                scored.put(subjects.get(index), new ScreenScores(results.get(index)));
            }
            return scored;
        }
        Map<String, String> handles = new LinkedHashMap<>();
        Map<String, List<String>> byHandle = new LinkedHashMap<>();
        int next = 1;
        for (ScreenItem item : items.values()) {
            String handle = "i" + next++;
            handles.put(handle, item.subjectPlayerId());
            byHandle.put(handle, item.lines());
        }
        call.guard(connection, byHandle, ScreeningCatalog.categories(ScreeningKind.GUARD_MODEL), deadline)
            .forEach((handle, found) -> scored.put(handles.get(handle), new ScreenScores(found)));
        return scored;
    }

    private Optional<ScreeningConnection> usable() {
        Optional<ScreeningConnection> ready = settings.state().ready();
        if (ready.isEmpty()) {
            return Optional.empty();
        }
        ScreeningConnection connection = ready.get();
        if (connection.kind() == ScreeningKind.GUARD_MODEL && settings.view().resolvedScope() != AiResolvedScope.LOCAL
            && !settings.settings().effectiveAcknowledgements()
                .holds(AcknowledgementKind.PUBLIC_SCREENING, ScreeningSettingsService.screenedHost(connection.baseUrl()))) {
            return Optional.empty();
        }
        return ready;
    }

    private static Instant nextDay(Instant now) {
        return UsageWindowEnds.endOf(UsageWindow.DAY, now);
    }

    private static String cacheKey(ScreeningConnection connection, ScreenItem item) {
        return CapabilityDigest.of(connection.kind().name(), connection.fingerprint(), item.joined());
    }

    private record ChunkResult(Map<String, ScreenScores> scores, @Nullable AiFailureKind refusal) {
    }
}
