package gg.modl.minecraft.core.chat.live;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.LiveChatMode;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRuleSet;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveRulesFetcherTest {
    private final List<CompletableFuture<LiveRuleSet>> requests = new ArrayList<>();
    private final List<Long> waits = new ArrayList<>();
    private final List<CompletableFuture<Void>> retries = new ArrayList<>();
    private final LiveChatRules rules = new LiveChatRules();
    private final SilentLogger logger = new SilentLogger();
    private final LiveRulesFetcher fetcher = new LiveRulesFetcher(() -> {
        CompletableFuture<LiveRuleSet> request = new CompletableFuture<>();
        requests.add(request);
        return request;
    }, rules, logger, millis -> {
        CompletableFuture<Void> retry = new CompletableFuture<>();
        waits.add(millis);
        retries.add(retry);
        return retry;
    });

    @Test
    void aNewRevisionIsFetchedOnceAndCompiled() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        assertEquals(1, requests.size());

        requests.get(0).complete(ruleSet("r1"));

        assertEquals("r1", rules.revision());
        assertTrue(rules.evaluate(UUID.randomUUID(), "a badword here").blocks());
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        assertEquals(1, requests.size());
    }

    @Test
    void turningChatModerationOffDropsTheRules() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_ACT, "r1"));
        requests.get(0).complete(ruleSet("r1"));

        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OFF, "r1"));

        assertNull(rules.revision());
        assertTrue(rules.evaluate(UUID.randomUUID(), "badword").hits().isEmpty());
    }

    @Test
    void aFetchThatAnswersAfterChatModerationTurnedOffLoadsNothing() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_ACT, "r1"));
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OFF, "r1"));

        requests.get(0).complete(ruleSet("r1"));

        assertNull(rules.revision());
        assertTrue(rules.evaluate(UUID.randomUUID(), "badword").hits().isEmpty());
        assertTrue(retries.isEmpty());
    }

    @Test
    void aFetchThatAnswersAfterStopLoadsNothing() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        fetcher.stop();

        requests.get(0).complete(ruleSet("r1"));

        assertNull(rules.revision());
    }

    @Test
    void anOlderFetchThatAnswersAfterANewerRequestIsDropped() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r2"));

        requests.get(0).complete(ruleSet("r1"));
        assertNull(rules.revision());

        requests.get(1).complete(ruleSet("r2"));
        assertEquals("r2", rules.revision());
        assertTrue(retries.isEmpty());
    }

    @Test
    void aFailedFetchIsRetriedWithBackoffWhileTheSummaryAsksForTheRevision() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_MEASURE, "r2"));
        requests.get(0).completeExceptionally(new IllegalStateException("offline"));

        assertEquals(1, logger.warnings.size());
        assertEquals(Collections.singletonList(LiveRulesFetcher.FIRST_RETRY_MILLIS), waits);
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_MEASURE, "r2"));
        assertEquals(1, requests.size());

        retries.get(0).complete(null);
        assertEquals(2, requests.size());
        requests.get(1).completeExceptionally(new IllegalStateException("offline"));
        assertEquals(LiveRulesFetcher.FIRST_RETRY_MILLIS * 2, waits.get(1));
        assertEquals(1, logger.warnings.size());

        retries.get(1).complete(null);
        requests.get(2).complete(ruleSet("r2"));
        assertEquals("r2", rules.revision());
        assertEquals(2, retries.size());
    }

    @Test
    void aNewRevisionDuringTheBackoffIsFetchedAtOnceAndTheOldTimerDoesNothing() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        requests.get(0).completeExceptionally(new IllegalStateException("offline"));

        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r2"));

        assertEquals(2, requests.size());
        assertTrue(retries.get(0).isCancelled());
        retries.get(0).complete(null);
        assertEquals(2, requests.size());
        requests.get(1).complete(ruleSet("r2"));
        assertEquals("r2", rules.revision());
    }

    @Test
    void aFailureOfAnOlderRequestDoesNotDelayTheNewerOne() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r1"));
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r2"));

        requests.get(0).completeExceptionally(new IllegalStateException("offline"));

        assertTrue(waits.isEmpty());
        assertTrue(logger.warnings.isEmpty());
        requests.get(1).complete(ruleSet("r2"));
        assertEquals("r2", rules.revision());
    }

    @Test
    void theBackoffIsCappedAndStopsWhenChatModerationTurnsOff() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r3"));
        for (int attempt = 0; attempt < 10; attempt++) {
            requests.get(attempt).completeExceptionally(new IllegalStateException("offline"));
            retries.get(attempt).complete(null);
        }
        assertEquals(LiveRulesFetcher.MAX_RETRY_MILLIS, waits.get(waits.size() - 1));

        requests.get(10).completeExceptionally(new IllegalStateException("offline"));
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OFF, "r3"));

        assertTrue(retries.get(10).isCancelled());
        assertEquals(11, requests.size());
    }

    @Test
    void aRuleSetThatDoesNotCompileWarnsOnceAndWaitsForANewRevision() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r4"));
        requests.get(0).complete(invalidRuleSet("r4"));

        assertEquals(1, logger.warnings.size());
        String warning = logger.warnings.get(0);
        assertTrue(warning.startsWith(LiveRulesFetcher.RULES_REFUSED_PREFIX), warning);
        assertTrue(warning.contains("REGEX_RULE"), warning);
        assertTrue(warning.endsWith(LiveRulesFetcher.RULES_REFUSED_SUFFIX), warning);
        assertTrue(waits.isEmpty());
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r4"));
        assertEquals(1, requests.size());
        assertNull(rules.revision());

        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_OBSERVE, "r5"));
        assertEquals(2, requests.size());
        requests.get(1).complete(ruleSet("r5"));
        assertEquals("r5", rules.revision());
        assertEquals(1, logger.warnings.size());
    }

    private static LiveRuleSet invalidRuleSet(String revision) {
        return LiveRuleSet.newBuilder().setRevision(revision)
                .setRules(LiveRules.newBuilder().addRegexRules(LiveRegexRule.newBuilder().setId("broken").setPattern("(unclosed")
                        .setAction(LiveRuleAction.LIVE_RULE_ACTION_BLOCK))).build();
    }

    private static LiveSettingsSummary summary(LiveChatMode mode, String revision) {
        return LiveSettingsSummary.newBuilder().setVersion(1).setChatMode(mode).setRulesRevision(revision)
                .setSegmentMinSeconds(1).setSegmentMaxSeconds(1).build();
    }

    private static LiveRuleSet ruleSet(String revision) {
        return LiveRuleSet.newBuilder().setRevision(revision)
                .setRules(LiveRuleSets.rules("slurs", LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "badword")).build();
    }

    private static final class SilentLogger implements PluginLogger {
        private final List<String> warnings = new ArrayList<>();

        @Override public void info(String message) {}
        @Override public void warning(String message) { warnings.add(message); }
        @Override public void severe(String message) {}
    }
}
