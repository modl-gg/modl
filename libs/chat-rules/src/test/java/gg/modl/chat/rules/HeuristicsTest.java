package gg.modl.chat.rules;

import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static gg.modl.chat.rules.TestRules.NOW;
import static gg.modl.chat.rules.TestRules.compile;
import static gg.modl.chat.rules.TestRules.evaluate;
import static gg.modl.chat.rules.TestRules.heuristic;
import static gg.modl.chat.rules.TestRules.terms;
import static gg.modl.chat.rules.TestRules.withHeuristics;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeuristicsTest {
    private static final LiveRuleAction FLAG = LiveRuleAction.LIVE_RULE_ACTION_FLAG;
    private static final LiveRuleAction WARN = LiveRuleAction.LIVE_RULE_ACTION_WARN;
    private static final LiveRuleAction BLOCK = LiveRuleAction.LIVE_RULE_ACTION_BLOCK;
    private static final long SECOND = TimeUnit.SECONDS.toMillis(1);

    @Test
    void messageRateCountsTheMessagesInsideTheWindow() {
        ChatRuleEngine engine = compile(withHeuristics(LiveHeuristics.newBuilder().setMessageRate(heuristic(WARN, 3, 5)).build()));
        SpeakerHistory history = new SpeakerHistory();

        assertEquals(RuleAction.NONE, say(engine, history, 0, "one").action());
        assertEquals(RuleAction.NONE, say(engine, history, SECOND, "two").action());
        assertEquals(RuleAction.WARN, say(engine, history, 2 * SECOND, "three").action());
        assertEquals(RuleAction.NONE, say(engine, history, 9 * SECOND, "later").action());
    }

    @Test
    void repetitionCountsIdenticalNormalizedMessages() {
        ChatRuleEngine engine = compile(withHeuristics(LiveHeuristics.newBuilder().setRepetition(heuristic(BLOCK, 3, 60)).build()));
        SpeakerHistory history = new SpeakerHistory();

        say(engine, history, 0, "buy my stuff");
        say(engine, history, SECOND, "something else");
        say(engine, history, 2 * SECOND, "BUY  my stuff!");
        RuleVerdict third = say(engine, history, 3 * SECOND, "b u y my stuff");

        assertTrue(third.blocks());
        assertEquals(Collections.singletonList("heuristic:repetition"), third.loggedHitIds());
        assertEquals(RuleAction.NONE, say(engine, history, 120 * SECOND, "buy my stuff").action());
    }

    @Test
    void similarityCatchesNearDuplicates() {
        ChatRuleEngine engine = compile(withHeuristics(LiveHeuristics.newBuilder().setSimilarity(heuristic(FLAG, 2, 60)).build()));
        SpeakerHistory history = new SpeakerHistory();

        say(engine, history, 0, "join play.example.net for free ranks today");
        RuleVerdict similar = say(engine, history, SECOND, "join play.example.net for free ranks today!!!1");
        RuleVerdict different = say(engine, history, 2 * SECOND, "what time does the event start tonight");
        RuleVerdict shortMessage = say(engine, history, 3 * SECOND, "ok");
        RuleVerdict shortAgain = say(engine, history, 4 * SECOND, "ok");

        assertEquals(RuleAction.FLAG, similar.action());
        assertEquals(RuleAction.NONE, different.action());
        assertEquals(RuleAction.NONE, shortMessage.action());
        assertEquals(RuleAction.NONE, shortAgain.action());
    }

    @Test
    void capsNeedsEnoughLettersAndTheShareOfCapitals() {
        ChatRuleEngine engine = compile(withHeuristics(LiveHeuristics.newBuilder().setCaps(heuristic(WARN, 80, 0)).build()));

        assertEquals(RuleAction.WARN, evaluate(engine, "WHY IS NOBODY HELPING").action());
        assertEquals(RuleAction.WARN, evaluate(engine, "\u0412\u0421\u0415 \u0421\u042e\u0414\u0410 \u0411\u042b\u0421\u0422\u0420\u041e").action());
        assertEquals(RuleAction.NONE, evaluate(engine, "LOL OK").action());
        assertEquals(RuleAction.NONE, evaluate(engine, "Why is nobody HELPING").action());
    }

    @Test
    void marksAndInvisibleCharactersDoNotDiluteCaps() {
        ChatRuleEngine engine = compile(withHeuristics(LiveHeuristics.newBuilder().setCaps(heuristic(WARN, 70, 0)).build()));
        StringBuilder invisible = new StringBuilder();
        StringBuilder decorated = new StringBuilder();
        for (char letter : "SHUT UP NOOB TEAM".toCharArray()) {
            invisible.append(letter).append(letter == ' ' ? "" : "\u034f\ufe0f\u3164");
            decorated.append(letter).append(letter == ' ' ? "" : "\u0334\u0335\u0336");
        }

        assertEquals(RuleAction.WARN, evaluate(engine, "SHUT UP NOOB TEAM").action());
        assertEquals(RuleAction.WARN, evaluate(engine, invisible.toString()).action());
        assertEquals(RuleAction.WARN, evaluate(engine, decorated.toString()).action());
    }

    @ParameterizedTest
    @ValueSource(strings = {"join discord.gg/abcdef", "https://evil.example/path", "visit WWW.Example.ORG now", "free-ranks.shop!",
            "\uff44\uff49\uff53\uff43\uff4f\uff52\uff44\uff0e\uff47\uff47", "http://ok.thanks", "www.ok.thanks", "see ok.thanks/rules",
            "shop.\u0440\u0444", "shop.XN--P1AI", "lol.fun/rules", "http://yes.no", "www.it.is", "play.mc.net", "discord.gg",
            "join mcc.gg now", "play pvp.net", "abc.gg", "lol.fun", "pvp.me", "join..discord.gg/abc", "discord.gg..",
            "look...evil-shop.com", "play.example.net...come now",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.evil-shop.com"})
    void linksOutsideTheAllowlistAreCaught(String message) {
        assertEquals(RuleAction.FLAG, evaluate(linkEngine(), message).action(), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"see modl.gg for the rules", "our store is at store.modl.gg", "MODL.GG", "version 1.21.4", "i.e. no",
            "ends with a dot.", "-.-",
            "ok.thanks", "gg.wp", "Mr.Smith", "fine.thanks a lot", "yes.no", "ok.so what", "hi.how are you", "it.is fine",
            "see..modl.gg", "wait...what", "i.e...no", "ok...so what"})
    void allowedHostsAndOrdinaryTextAreNotLinks(String message) {
        assertEquals(RuleAction.NONE, evaluate(linkEngine(), message).action(), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"connect to 192.168.0.12", "ip:10.0.0.1:25565", "try 2001:db8::1 instead", "::ffff:1.2.3.4",
            "\uff11\uff19\uff12.\uff11\uff16\uff18.\uff10.\uff11", "1..192.168.0.12", "ip:2001:db8::1", "join 2001:db8::1.",
            "2001:db8::"})
    void addressesAreCaught(String message) {
        assertEquals(RuleAction.BLOCK, evaluate(addressEngine(), message).action(), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"version 1.21.4", "it is 12:30:45", "a::b", "999.1.1.1", "cafe:bad", "score 3:2",
            "time: 12:30:45:", "wait..."})
    void ordinaryNumbersAreNotAddresses(String message) {
        assertEquals(RuleAction.NONE, evaluate(addressEngine(), message).action(), message);
    }

    @Test
    void newAccountsRaiseOnlyAnotherHit() {
        LiveRules rules = LiveRules.newBuilder()
                .addTermLists(terms("mild", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD, FLAG, "noob"))
                .setHeuristics(LiveHeuristics.newBuilder().setNewAccounts(heuristic(BLOCK, 24, 0)))
                .build();
        ChatRuleEngine engine = compile(rules);
        SpeakerContext fresh = SpeakerContext.withoutHistory(NOW).withFirstSeen(NOW - TimeUnit.HOURS.toMillis(2));
        SpeakerContext settled = SpeakerContext.withoutHistory(NOW).withFirstSeen(NOW - TimeUnit.DAYS.toMillis(2));
        SpeakerContext skewed = SpeakerContext.withoutHistory(NOW).withFirstSeen(NOW + TimeUnit.MINUTES.toMillis(5));
        SpeakerContext unknown = SpeakerContext.withoutHistory(NOW);

        assertEquals(RuleAction.NONE, engine.evaluate(fresh, "hello there").action());
        assertEquals(RuleAction.BLOCK, engine.evaluate(fresh, "you noob").action());
        assertEquals(Arrays.asList("heuristic:new_accounts", "term:mild"), engine.evaluate(fresh, "you noob").loggedHitIds());
        assertEquals(RuleAction.FLAG, engine.evaluate(settled, "you noob").action());
        assertEquals(RuleAction.BLOCK, engine.evaluate(skewed, "you noob").action());
        assertEquals(RuleAction.NONE, engine.evaluate(skewed, "hello there").action());
        assertEquals(RuleAction.FLAG, engine.evaluate(unknown, "you noob").action());
    }

    @Test
    void withoutHistoryTheSpamHeuristicsStaySilent() {
        ChatRuleEngine engine = compile(withHeuristics(LiveHeuristics.newBuilder()
                .setMessageRate(heuristic(BLOCK, 2, 10))
                .setRepetition(heuristic(BLOCK, 2, 10))
                .setSimilarity(heuristic(BLOCK, 2, 10))
                .build()));

        for (int i = 0; i < 5; i++) {
            assertEquals(RuleAction.NONE, evaluate(engine, "the same message again and again").action());
        }
    }

    private static ChatRuleEngine linkEngine() {
        return compile(withHeuristics(LiveHeuristics.newBuilder().setLinks(heuristic(FLAG, 0, 0)).addLinkAllowlist("modl.gg").build()));
    }

    private static ChatRuleEngine addressEngine() {
        return compile(withHeuristics(LiveHeuristics.newBuilder().setIpAddresses(heuristic(BLOCK, 0, 0)).build()));
    }

    private static RuleVerdict say(ChatRuleEngine engine, SpeakerHistory history, long offset, String message) {
        return engine.evaluate(SpeakerContext.of(history, NOW + offset), message);
    }
}
