package gg.modl.minecraft.core.chat.live;

import gg.modl.proto.modl.v1.LiveRuleSet;

import java.util.concurrent.CompletableFuture;

public interface LiveModerationClient {
    CompletableFuture<LiveRuleSet> liveRules();
}
