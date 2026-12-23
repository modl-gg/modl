package gg.modl.chat.vectors;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.InvalidRuleSetException;
import gg.modl.chat.rules.RuleDataVersions;
import gg.modl.chat.rules.RuleSetCompiler;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.chat.rules.SpeakerContext;
import gg.modl.chat.rules.SpeakerHistory;
import gg.modl.chat.text.BundledResource;
import gg.modl.chat.text.Sha256;
import gg.modl.proto.modl.v1.LiveHeuristic;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class EngineBehavior {
    public static final String PROBES = "behavior-probes.txt";

    private static final long PROBE_INTERVAL_MILLIS = TimeUnit.SECONDS.toMillis(1);
    private static final long PROBE_ACCOUNT_AGE_MILLIS = TimeUnit.HOURS.toMillis(1);

    private EngineBehavior() {
    }

    public static String record() {
        return RuleDataVersions.record(digest());
    }

    public static String digest() {
        ChatRuleEngine engine;
        try {
            engine = RuleSetCompiler.compile(probeRules());
        } catch (InvalidRuleSetException e) {
            throw new IllegalStateException("The behavior probe rules do not compile: " + e.getMessage(), e);
        }
        StringBuilder behavior = new StringBuilder(RuleDataVersions.dataVersions());
        SpeakerHistory history = new SpeakerHistory();
        long now = 0;
        for (String probe : probes()) {
            now += PROBE_INTERVAL_MILLIS;
            RuleVerdict verdict = engine.evaluate(SpeakerContext.of(history, now).withFirstSeen(now - PROBE_ACCOUNT_AGE_MILLIS), probe);
            behavior.append(CodePointEscapes.escape(verdict.normalized().folded())).append('\t')
                    .append(CodePointEscapes.escape(verdict.normalized().words())).append('\t')
                    .append(verdict.action()).append('\t').append(verdict.hits()).append('\n');
        }
        return Sha256.hex(behavior.toString());
    }

    public static List<String> probes() {
        List<String> probes = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(probeBytes()), StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (!line.isEmpty()) {
                    probes.add(CodePointEscapes.unescape(line));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(PROBES + " cannot be read", e);
        }
        return Collections.unmodifiableList(probes);
    }

    public static byte[] probeBytes() {
        return BundledResource.bytes(EngineBehavior.class, PROBES);
    }

    private static LiveRules probeRules() {
        LiveRuleAction flag = LiveRuleAction.LIVE_RULE_ACTION_FLAG;
        LiveRuleAction warn = LiveRuleAction.LIVE_RULE_ACTION_WARN;
        LiveRuleAction block = LiveRuleAction.LIVE_RULE_ACTION_BLOCK;
        return LiveRules.newBuilder()
                .addTermLists(terms("whole", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD, block, "fuck", "shit", "ass", "bitch", "kill", "kys", "hello",
                        "\u3070\u304b", "\u0915\u093e\u0932\u093e"))
                .addTermLists(terms("anywhere", LiveMatchMode.LIVE_MATCH_MODE_ANYWHERE, warn, "nigger", "paypal", "apple", "ass"))
                .addTermLists(terms("prefix", LiveMatchMode.LIVE_MATCH_MODE_PREFIX, flag, "gold", "steve", "abo"))
                .addTermLists(terms("suffix", LiveMatchMode.LIVE_MATCH_MODE_SUFFIX, flag, "shop", "crme"))
                .addAllowTerms("assassin")
                .addAllowTerms("classic")
                .addRegexRules(regex("filtered", "(?i)\\bbuy\\s+\\w+\\s+gold\\b", warn))
                .addRegexRules(regex("unfiltered", "\\d{3}\\.\\d+", flag))
                .setHeuristics(LiveHeuristics.newBuilder()
                        .setMessageRate(heuristic(flag, 20, 10))
                        .setRepetition(heuristic(warn, 3, 60))
                        .setSimilarity(heuristic(flag, 2, 60))
                        .setCaps(heuristic(warn, 70, 0))
                        .setLinks(heuristic(flag, 0, 0))
                        .setIpAddresses(heuristic(block, 0, 0))
                        .setNewAccounts(heuristic(block, 24, 0))
                        .addLinkAllowlist("modl.gg"))
                .build();
    }

    private static LiveTermList terms(String id, LiveMatchMode mode, LiveRuleAction action, String... terms) {
        LiveTermList.Builder list = LiveTermList.newBuilder().setId(id).setMatchMode(mode).setAction(action);
        for (String term : terms) {
            list.addTerms(term);
        }
        return list.build();
    }

    private static LiveRegexRule regex(String id, String pattern, LiveRuleAction action) {
        return LiveRegexRule.newBuilder().setId(id).setPattern(pattern).setAction(action).build();
    }

    private static LiveHeuristic heuristic(LiveRuleAction action, int threshold, int windowSeconds) {
        return LiveHeuristic.newBuilder().setAction(action).setThreshold(threshold).setWindowSeconds(windowSeconds).build();
    }
}
