package gg.modl.minecraft.core.chat.live;

import gg.modl.chat.rules.InvalidRuleSetException;
import gg.modl.chat.rules.RuleSetCompiler;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.LiveChatMode;
import gg.modl.proto.modl.v1.LiveRuleSet;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.jspecify.annotations.Nullable;

public final class LiveRulesFetcher {
    private final LiveModerationClient client;
    private final LiveChatRules rules;
    private final PluginLogger logger;
    private @Nullable String requested;

    public LiveRulesFetcher(LiveModerationClient client, LiveChatRules rules, PluginLogger logger) {
        this.client = client;
        this.rules = rules;
        this.logger = logger;
    }

    public synchronized void apply(LiveSettingsSummary live) {
        if (!checksChat(live.getChatMode())) {
            requested = null;
            rules.clear();
            return;
        }
        String revision = live.getRulesRevision();
        if (revision.equals(rules.revision()) || revision.equals(requested)) return;
        requested = revision;
        Futures.whenComplete(client.liveRules(), (ruleSet, failure) -> {
            if (failure != null || ruleSet == null) {
                fetchFailed(revision, failure);
            } else {
                compile(ruleSet);
            }
        }, logger);
    }

    public synchronized void stop() {
        requested = null;
        rules.clear();
    }

    private void compile(LiveRuleSet ruleSet) {
        try {
            rules.use(ruleSet.getRevision(), RuleSetCompiler.compile(ruleSet.getRules()));
        } catch (InvalidRuleSetException invalid) {
            logger.debug("[live] The chat rules from the panel could not be compiled: " + invalid.getMessage());
        } finally {
            synchronized (this) {
                requested = null;
            }
        }
    }

    private synchronized void fetchFailed(String revision, @Nullable Throwable failure) {
        if (revision.equals(requested)) requested = null;
        logger.debug("[live] Could not fetch the chat rules: " + failure);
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
