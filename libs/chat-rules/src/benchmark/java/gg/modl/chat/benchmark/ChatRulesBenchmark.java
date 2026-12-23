package gg.modl.chat.benchmark;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.InvalidRuleSetException;
import gg.modl.chat.rules.RuleLimits;
import gg.modl.chat.rules.RuleSetCompiler;
import gg.modl.chat.rules.SpamGuard;
import gg.modl.chat.rules.SpeakerContext;
import gg.modl.proto.modl.v1.LiveHeuristic;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

public final class ChatRulesBenchmark {
    private static final int MESSAGE_LENGTH = 256;
    private static final int MESSAGES = 2_000;
    private static final int SPEAKERS = 200;
    private static final int WARMUP = 50_000;
    private static final int MEASURED = 200_000;
    private static final int HOSTILE_WARMUP = 5_000;
    private static final int HOSTILE_MEASURED = 20_000;
    private static final int TERM_LISTS = 10;
    private static final int TERMS_PER_LIST = RuleLimits.MAX_TERMS / TERM_LISTS;
    private static final int ALLOW_TERMS = 200;
    private static final int[] REGEX_TIERS = {0, 10, RuleLimits.MAX_REGEX_RULES};
    private static final long SEED = 0x6D6F646CL;
    private static final double NANOS_PER_MICRO = 1_000.0;
    private static final double P50 = 0.50;
    private static final double P99 = 0.99;
    private static final double P999 = 0.999;
    private static final double BUDGET_P99_MICROS = 50.0;
    private static final String UNFILTERED_SHAPE = "[%s]{3}x\\d";
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz";
    private static final String[] FILLER = {"hello", "anyone", "trade", "diamonds", "spawn", "1.21.4", "GG", "lol", "w0rld", "\u043f\u0440\u0438\u0432\u0435\u0442",
            "caf\u00e9", "\uff46\uff55\uff4c\uff4c", "a s s i s t", "discord.gg/x", "10.0.0.1", "!!!", "\ud83d\ude00", "p\u0430ypal"};

    private ChatRulesBenchmark() {
    }

    public static void main(String[] args) throws IOException, InvalidRuleSetException {
        StringBuilder report = new StringBuilder(String.format(Locale.ROOT, "chat-rules benchmark on Java %s, %d evaluations of %d-character messages%n"
                + "%d terms in %d lists, %d allowed terms, every heuristic, and the regex rules named per line, the first %d of them without required text%n",
                System.getProperty("java.version"), MEASURED, MESSAGE_LENGTH, TERM_LISTS * TERMS_PER_LIST, TERM_LISTS, ALLOW_TERMS, RuleLimits.MAX_UNFILTERED_REGEX_RULES));
        for (int regexRules : REGEX_TIERS) {
            report.append(measure(regexRules));
        }
        report.append(measureHostile());
        System.out.print(report);
        if (args.length > 0) {
            Path output = Paths.get(args[0]);
            Path parent = output.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(output, report.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String measure(int regexRules) throws InvalidRuleSetException {
        Random random = new Random(SEED);
        ChatRuleEngine engine = RuleSetCompiler.compile(rules(random, regexRules));
        String[] messages = messages(random);
        UUID[] speakers = new UUID[SPEAKERS];
        for (int i = 0; i < speakers.length; i++) {
            speakers[i] = new UUID(random.nextLong(), random.nextLong());
        }
        SpamGuard guard = new SpamGuard();
        long clock = 0;
        for (int i = 0; i < WARMUP; i++) {
            clock += 50;
            engine.evaluate(SpeakerContext.of(guard.historyOf(speakers[i % SPEAKERS]), clock), messages[i % MESSAGES]);
        }
        long[] samples = new long[MEASURED];
        for (int i = 0; i < MEASURED; i++) {
            clock += 50;
            SpeakerContext speaker = SpeakerContext.of(guard.historyOf(speakers[i % SPEAKERS]), clock);
            String message = messages[i % MESSAGES];
            long start = System.nanoTime();
            engine.evaluate(speaker, message);
            samples[i] = System.nanoTime() - start;
        }
        return line(String.format(Locale.ROOT, "%2d regex rules", regexRules), samples);
    }

    private static String measureHostile() throws InvalidRuleSetException {
        ChatRuleEngine engine = RuleSetCompiler.compile(LiveRules.newBuilder()
                .addRegexRules(LiveRegexRule.newBuilder().setId("nested").setPattern("(a+)+b").setAction(LiveRuleAction.LIVE_RULE_ACTION_BLOCK))
                .addRegexRules(LiveRegexRule.newBuilder().setId("alternation").setPattern("(a|aa)+c").setAction(LiveRuleAction.LIVE_RULE_ACTION_BLOCK))
                .build());
        StringBuilder hostile = new StringBuilder(RuleLimits.MAX_INPUT_LENGTH);
        while (hostile.length() < RuleLimits.MAX_INPUT_LENGTH) {
            hostile.append('a');
        }
        String message = hostile.toString();
        for (int i = 0; i < HOSTILE_WARMUP; i++) {
            engine.evaluate(SpeakerContext.withoutHistory(i), message);
        }
        long[] samples = new long[HOSTILE_MEASURED];
        for (int i = 0; i < HOSTILE_MEASURED; i++) {
            SpeakerContext speaker = SpeakerContext.withoutHistory(i);
            long start = System.nanoTime();
            engine.evaluate(speaker, message);
            samples[i] = System.nanoTime() - start;
        }
        return line(String.format(Locale.ROOT, "catastrophic regex rules on %d repeated letters", RuleLimits.MAX_INPUT_LENGTH), samples);
    }

    private static String line(String label, long[] samples) {
        Arrays.sort(samples);
        double p99 = micros(samples, P99);
        return String.format(Locale.ROOT, "%s: p50 %.2f us, p99 %.2f us, p99.9 %.2f us, max %.2f us; budget p99 under %.0f us %s%n",
                label, micros(samples, P50), p99, micros(samples, P999), samples[samples.length - 1] / NANOS_PER_MICRO, BUDGET_P99_MICROS,
                p99 < BUDGET_P99_MICROS ? "met" : "missed");
    }

    private static double micros(long[] sorted, double quantile) {
        return sorted[Math.min(sorted.length - 1, (int) (sorted.length * quantile))] / NANOS_PER_MICRO;
    }

    private static LiveRules rules(Random random, int regexRules) {
        LiveRules.Builder rules = LiveRules.newBuilder();
        LiveMatchMode[] modes = {LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD, LiveMatchMode.LIVE_MATCH_MODE_ANYWHERE,
                LiveMatchMode.LIVE_MATCH_MODE_PREFIX, LiveMatchMode.LIVE_MATCH_MODE_SUFFIX};
        for (int list = 0; list < TERM_LISTS; list++) {
            LiveTermList.Builder terms = LiveTermList.newBuilder().setId("list" + list).setMatchMode(modes[list % modes.length])
                    .setAction(LiveRuleAction.LIVE_RULE_ACTION_FLAG);
            for (int term = 0; term < TERMS_PER_LIST; term++) {
                terms.addTerms(word(random, 4 + random.nextInt(8)));
            }
            rules.addTermLists(terms);
        }
        for (int term = 0; term < ALLOW_TERMS; term++) {
            rules.addAllowTerms(word(random, 8 + random.nextInt(6)));
        }
        String[] shapes = {"\\b%s\\d{2,4}\\b", "(?:%s|%s)[a-z]{0,8}", "%s\\s+%s", "^%s", "%s$"};
        for (int rule = 0; rule < regexRules; rule++) {
            String shape = rule < RuleLimits.MAX_UNFILTERED_REGEX_RULES ? UNFILTERED_SHAPE : shapes[rule % shapes.length];
            String pattern = String.format(Locale.ROOT, shape, word(random, 3), word(random, 4));
            rules.addRegexRules(LiveRegexRule.newBuilder().setId("regex" + rule).setPattern(pattern).setAction(LiveRuleAction.LIVE_RULE_ACTION_WARN));
        }
        rules.setHeuristics(LiveHeuristics.newBuilder()
                .setMessageRate(heuristic(5, 10))
                .setRepetition(heuristic(3, 60))
                .setSimilarity(heuristic(3, 60))
                .setCaps(heuristic(70, 0))
                .setLinks(heuristic(0, 0))
                .setIpAddresses(heuristic(0, 0))
                .setNewAccounts(heuristic(24, 0))
                .addLinkAllowlist("modl.gg")
                .addLinkAllowlist("example.com"));
        return rules.build();
    }

    private static LiveHeuristic heuristic(int threshold, int windowSeconds) {
        return LiveHeuristic.newBuilder().setAction(LiveRuleAction.LIVE_RULE_ACTION_FLAG).setThreshold(threshold).setWindowSeconds(windowSeconds).build();
    }

    private static String[] messages(Random random) {
        String[] messages = new String[MESSAGES];
        for (int i = 0; i < messages.length; i++) {
            StringBuilder message = new StringBuilder(MESSAGE_LENGTH + 16);
            while (message.length() < MESSAGE_LENGTH) {
                message.append(random.nextInt(3) == 0 ? FILLER[random.nextInt(FILLER.length)] : word(random, 2 + random.nextInt(7))).append(' ');
            }
            messages[i] = message.substring(0, MESSAGE_LENGTH);
        }
        return messages;
    }

    private static String word(Random random, int length) {
        StringBuilder word = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            word.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return word.toString();
    }
}
