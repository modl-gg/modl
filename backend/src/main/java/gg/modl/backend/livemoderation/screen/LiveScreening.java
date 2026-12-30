package gg.modl.backend.livemoderation.screen;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.screening.protocol.Classification;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningUse;
import gg.modl.backend.screening.usage.ScreeningUsage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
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

    public Optional<String> activeProviderName() {
        return usable().map(ScreeningConnection::providerName);
    }

    public boolean sendsToPublicProvider() {
        return settings.use().filter(ScreeningUse::allowed).filter(use -> !use.local()).isPresent();
    }

    public boolean acknowledgementMissing() {
        return settings.use().filter(use -> !use.allowed()).isPresent();
    }

    public ScreeningKind configuredKind() {
        return settings.use().map(ScreeningUse::connection).map(ScreeningConnection::kind).orElse(ScreeningKind.NONE);
    }

    public ScreenOutcome screen(List<ScreenItem> items) {
        Optional<ScreeningConnection> connection = usable();
        if (connection.isEmpty() || items.isEmpty()) {
            return ScreenOutcome.RULES_ONLY;
        }
        ScreeningConnection active = connection.get();
        Instant now = clock.instant();
        Map<String, ScreenScores> scores = new LinkedHashMap<>();
        List<ScreenItem> uncached = new ArrayList<>();
        for (ScreenItem item : items) {
            cache.find(cacheKey(active, item), now).ifPresentOrElse(found -> scores.put(item.key(), found),
                () -> uncached.add(item));
        }
        AiDeadline window = AiDeadline.after(WINDOW_BUDGET);
        int chunkSize = Math.max(1, ScreeningCall.maxItemsPerCall(active.kind()));
        for (int start = 0; start < uncached.size() && !window.expired(); start += chunkSize) {
            ChunkResult result = screenChunk(active, uncached.subList(start, Math.min(uncached.size(), start + chunkSize)), now);
            scores.putAll(result.scores());
            if (result.refused()) {
                break;
            }
        }
        return new ScreenOutcome(active.kind(), scores);
    }

    private ChunkResult screenChunk(ScreeningConnection connection, List<ScreenItem> chunk, Instant now) {
        Map<String, ScreenItem> byKey = new LinkedHashMap<>();
        chunk.forEach(item -> byKey.put(item.key(), item));
        long lines = chunk.stream().mapToLong(item -> item.lines().size()).sum();
        long tokens = chunk.stream().mapToLong(item -> item.joined().length() / CHARACTERS_PER_TOKEN + TOKENS_PER_ITEM).sum()
            + ScreeningCall.expectedOverheadTokens(connection.kind(), chunk.size());
        UsageUnit.ScreenedLines charge = new UsageUnit.ScreenedLines(lines, tokens, 1);
        UsageGuard.Admission admission = usage.admit(charge);
        if (admission.granted().isEmpty()) {
            if (admission.refusal() == AiFailureKind.DAILY_BUDGET) {
                notices.screeningLimited(UsageWindow.DAY.endOf(now));
            }
            return new ChunkResult(Map.of(), true);
        }
        Map<String, ScreenScores> scored = new LinkedHashMap<>();
        UsageUnit.ScreenedLines actual = charge;
        try (UsageGuard.Admitted admitted = admission.granted().get()) {
            Answer answer = answer(connection, byKey);
            Optional<AiFailureKind> failure = answer.failure();
            if (answer.tokens().isPresent()) {
                actual = new UsageUnit.ScreenedLines(lines, answer.tokens().get(), 1);
                if (failure.isEmpty() || failure.get().answered()) {
                    admitted.settle(actual);
                }
            }
            if (failure.isPresent()) {
                log.info("Live screening failed: kind {}", failure.get());
                admitted.failed(failure.get(), actual);
            } else {
                admitted.succeeded();
            }
            byKey.forEach((key, item) -> {
                ScreenScores found = answer.scores().get(key);
                if (found != null) {
                    scored.put(key, found);
                    cache.put(cacheKey(connection, item), found, now);
                }
            });
        }
        stats.add(LiveStats.Counter.SCREENED_TOKENS, actual.tokens());
        return new ChunkResult(scored, false);
    }

    private Answer answer(ScreeningConnection connection, Map<String, ScreenItem> items) {
        try {
            return call(connection, items);
        } catch (AiCallFailedException failed) {
            return new Answer(Map.of(), Optional.empty(), Optional.of(failed.failure().kind()));
        }
    }

    private Answer call(ScreeningConnection connection, Map<String, ScreenItem> items) throws AiCallFailedException {
        AiDeadline deadline = AiDeadline.after(DEADLINE);
        if (connection.kind() == ScreeningKind.MODERATION_API) {
            Map<String, ScreenScores> scored = new LinkedHashMap<>();
            List<String> keys = List.copyOf(items.keySet());
            List<Map<String, Double>> results = call.moderate(connection, items.values().stream().map(ScreenItem::joined).toList(),
                deadline);
            for (int index = 0; index < keys.size(); index++) {
                if (!results.get(index).isEmpty()) {
                    scored.put(keys.get(index), new ScreenScores(results.get(index)));
                }
            }
            return new Answer(scored, Optional.empty(), Optional.empty());
        }
        Map<String, String> handles = new LinkedHashMap<>();
        Map<String, List<String>> byHandle = new LinkedHashMap<>();
        int next = 1;
        for (ScreenItem item : items.values()) {
            String handle = "i" + next++;
            handles.put(handle, item.key());
            byHandle.put(handle, item.lines());
        }
        List<String> categories = ScreeningCatalog.categories(connection.kind());
        if (connection.kind() == ScreeningKind.AI_MODEL) {
            Classification classified = call.classify(connection, byHandle, categories, deadline);
            return new Answer(byKey(classified.scores(), handles), Optional.of(classified.tokens()), classified.failure());
        }
        return new Answer(byKey(call.guard(connection, byHandle, categories, deadline), handles), Optional.empty(), Optional.empty());
    }

    private static Map<String, ScreenScores> byKey(Map<String, Map<String, Double>> scores, Map<String, String> handles) {
        Map<String, ScreenScores> scored = new LinkedHashMap<>();
        scores.forEach((handle, found) -> scored.put(handles.get(handle), new ScreenScores(found)));
        return scored;
    }

    private Optional<ScreeningConnection> usable() {
        return settings.use().filter(ScreeningUse::allowed).map(ScreeningUse::connection);
    }

    private static String cacheKey(ScreeningConnection connection, ScreenItem item) {
        return CapabilityDigest.of(connection.kind().name(), connection.fingerprint(), item.joined());
    }

    private record Answer(Map<String, ScreenScores> scores, Optional<Long> tokens, Optional<AiFailureKind> failure) {
    }

    private record ChunkResult(Map<String, ScreenScores> scores, boolean refused) {
    }
}
