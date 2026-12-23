package gg.modl.minecraft.core.chat.live;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.LiveChatMode;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRuleSet;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveRulesFetcherTest {
    private final List<CompletableFuture<LiveRuleSet>> requests = new ArrayList<>();
    private final LiveChatRules rules = new LiveChatRules();
    private final LiveRulesFetcher fetcher = new LiveRulesFetcher(() -> {
        CompletableFuture<LiveRuleSet> request = new CompletableFuture<>();
        requests.add(request);
        return request;
    }, rules, new SilentLogger());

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
    void aFailedFetchIsRetriedOnTheNextSummary() {
        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_MEASURE, "r2"));
        requests.get(0).completeExceptionally(new IllegalStateException("offline"));

        fetcher.apply(summary(LiveChatMode.LIVE_CHAT_MODE_MEASURE, "r2"));

        assertEquals(2, requests.size());
        assertNull(rules.revision());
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
        @Override public void info(String message) {}
        @Override public void warning(String message) {}
        @Override public void severe(String message) {}
    }
}
