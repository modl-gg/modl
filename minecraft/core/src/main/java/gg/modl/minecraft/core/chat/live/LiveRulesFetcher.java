package gg.modl.minecraft.core.chat.live;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.InvalidRuleSetException;
import gg.modl.chat.rules.RuleSetCompiler;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.LiveChatMode;
import gg.modl.proto.modl.v1.LiveRuleSet;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongFunction;

public final class LiveRulesFetcher {
    static final long FIRST_RETRY_MILLIS = 5_000;
    static final long MAX_RETRY_MILLIS = 60_000;
    static final String FETCH_FAILED = "Could not load the live moderation chat rules from the panel; modl keeps retrying.";
    static final String RULES_REFUSED_PREFIX = "Could not use the live moderation chat rules from the panel: ";
    static final String RULES_REFUSED_SUFFIX = ". Chat keeps the rules it had until the rules are saved again or modl is updated.";
    private static final int MAX_DOUBLINGS = 4;

    private final LiveModerationClient client;
    private final LiveChatRules rules;
    private final PluginLogger logger;
    private final LongFunction<CompletableFuture<Void>> delay;
    private @Nullable String wanted;
    private @Nullable String requested;
    private @Nullable String refused;
    private @Nullable CompletableFuture<Void> retry;
    private int failures;

    public LiveRulesFetcher(LiveModerationClient client, LiveChatRules rules, PluginLogger logger) {
        this(client, rules, logger, millis -> Java8Collections.delay(millis, TimeUnit.MILLISECONDS));
    }

    LiveRulesFetcher(LiveModerationClient client, LiveChatRules rules, PluginLogger logger,
                     LongFunction<CompletableFuture<Void>> delay) {
        this.client = client;
        this.rules = rules;
        this.logger = logger;
        this.delay = delay;
    }

    public synchronized void apply(LiveSettingsSummary live) {
        if (!checksChat(live.getChatMode())) {
            forget();
            return;
        }
        String revision = live.getRulesRevision();
        if (!revision.equals(wanted)) settled();
        wanted = revision;
        if (revision.equals(rules.revision())) {
            settled();
            return;
        }
        if (revision.equals(requested) || revision.equals(refused) || retry != null) return;
        fetch(revision);
    }

    public synchronized void stop() {
        forget();
    }

    private void forget() {
        wanted = null;
        requested = null;
        refused = null;
        settled();
        rules.clear();
    }

    private void settled() {
        failures = 0;
        CompletableFuture<Void> pending = retry;
        retry = null;
        if (pending != null) pending.cancel(false);
    }

    private void fetch(String revision) {
        requested = revision;
        Futures.whenComplete(client.liveRules(), (ruleSet, failure) -> {
            if (failure != null || ruleSet == null) {
                fetchFailed(revision, failure);
            } else {
                compile(revision, ruleSet);
            }
        }, logger);
    }

    private void compile(String revision, LiveRuleSet ruleSet) {
        ChatRuleEngine engine;
        try {
            engine = RuleSetCompiler.compile(ruleSet.getRules());
        } catch (InvalidRuleSetException invalid) {
            refuse(revision, ruleSet.getRevision(), invalid);
            return;
        }
        install(revision, ruleSet.getRevision(), engine);
    }

    private synchronized void install(String revision, String servedRevision, ChatRuleEngine engine) {
        String current = wanted;
        if (current == null || !revision.equals(requested)) return;
        requested = null;
        rules.use(servedRevision, engine);
        if (current.equals(servedRevision)) {
            settled();
        } else {
            scheduleRetry();
        }
    }

    private synchronized void refuse(String revision, String servedRevision, InvalidRuleSetException invalid) {
        if (wanted == null || !revision.equals(requested)) return;
        requested = null;
        settled();
        if (servedRevision.equals(refused)) return;
        refused = servedRevision;
        logger.warning(RULES_REFUSED_PREFIX + invalid.getMessage() + RULES_REFUSED_SUFFIX);
    }

    private synchronized void fetchFailed(String revision, @Nullable Throwable failure) {
        if (wanted == null || !revision.equals(requested)) return;
        requested = null;
        failures++;
        if (failures == 1) {
            logger.warning(FETCH_FAILED);
        }
        logger.debug("[live] Could not fetch the chat rules: " + failure);
        scheduleRetry();
    }

    private void scheduleRetry() {
        if (retry != null) return;
        long wait = Math.min(MAX_RETRY_MILLIS, FIRST_RETRY_MILLIS << Math.min(Math.max(failures - 1, 0), MAX_DOUBLINGS));
        CompletableFuture<Void> scheduled = delay.apply(wait);
        retry = scheduled;
        Futures.whenComplete(scheduled, (elapsed, cancelled) -> {
            if (cancelled == null) retryNow(scheduled);
        }, logger);
    }

    private synchronized void retryNow(CompletableFuture<Void> scheduled) {
        if (retry != scheduled) return;
        retry = null;
        String current = wanted;
        if (current != null && requested == null && !current.equals(rules.revision()) && !current.equals(refused)) {
            fetch(current);
        }
    }

    static boolean checksChat(LiveChatMode mode) {
        switch (mode) {
            case LIVE_CHAT_MODE_MEASURE:
            case LIVE_CHAT_MODE_OBSERVE:
            case LIVE_CHAT_MODE_ACT:
                return true;
            case LIVE_CHAT_MODE_OFF:
            case LIVE_CHAT_MODE_UNSPECIFIED:
            case UNRECOGNIZED:
                return false;
        }
        return false;
    }
}
