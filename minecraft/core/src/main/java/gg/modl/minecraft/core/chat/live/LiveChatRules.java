package gg.modl.minecraft.core.chat.live;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.RuleAction;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.chat.rules.SpamGuard;
import gg.modl.chat.rules.SpeakerContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class LiveChatRules {
    private final AtomicReference<@Nullable Loaded> loaded = new AtomicReference<>();
    private final SpamGuard spamGuard = new SpamGuard();
    private final Map<UUID, Held> held = new ConcurrentHashMap<>();
    private final Map<UUID, Long> firstSeen = new ConcurrentHashMap<>();

    public void use(String revision, ChatRuleEngine engine) {
        loaded.set(new Loaded(revision, engine));
    }

    public void clear() {
        loaded.set(null);
    }

    public @Nullable String revision() {
        Loaded current = loaded.get();
        return current != null ? current.revision : null;
    }

    public void joined(UUID speaker, @Nullable Long firstSeenMillis) {
        if (firstSeenMillis == null) {
            firstSeen.remove(speaker);
        } else {
            firstSeen.put(speaker, firstSeenMillis);
        }
    }

    public void forget(UUID speaker) {
        spamGuard.forget(speaker);
        held.remove(speaker);
        firstSeen.remove(speaker);
    }

    public void hold(UUID speaker, String message, List<String> hits) {
        if (hits.isEmpty()) {
            held.remove(speaker);
        } else {
            held.put(speaker, new Held(message, hits));
        }
    }

    public void drop(UUID speaker) {
        held.remove(speaker);
    }

    public List<String> takeHeld(UUID speaker, String delivered) {
        Held checked = held.remove(speaker);
        if (checked == null) return Collections.<String>emptyList();
        return DecoratedMessage.keeps(checked.message, delivered) ? checked.hits : stillMatching(speaker, checked.hits, delivered);
    }

    private List<String> stillMatching(UUID speaker, List<String> hits, String delivered) {
        Loaded current = loaded.get();
        if (current == null) return Collections.<String>emptyList();
        SpeakerContext context = contextOf(speaker, SpeakerContext.withoutHistory(System.currentTimeMillis()));
        List<String> matching = new ArrayList<>(hits);
        matching.retainAll(current.engine.evaluate(context, delivered).loggedHitIds());
        return Collections.unmodifiableList(matching);
    }

    public Outcome evaluate(UUID speaker, String message) {
        Loaded current = loaded.get();
        if (current == null) return Outcome.NONE;
        SpeakerContext context = contextOf(speaker, SpeakerContext.of(spamGuard.historyOf(speaker), System.currentTimeMillis()));
        RuleVerdict verdict = current.engine.evaluate(context, message);
        return new Outcome(verdict.action(), verdict.loggedHitIds());
    }

    private SpeakerContext contextOf(UUID speaker, SpeakerContext context) {
        Long seen = firstSeen.get(speaker);
        return seen != null ? context.withFirstSeen(seen) : context;
    }

    private static final class Held {
        private final String message;
        private final List<String> hits;

        private Held(String message, List<String> hits) {
            this.message = message;
            this.hits = hits;
        }
    }

    private static final class Loaded {
        private final String revision;
        private final ChatRuleEngine engine;

        private Loaded(String revision, ChatRuleEngine engine) {
            this.revision = revision;
            this.engine = engine;
        }
    }

    public static final class Outcome {
        public static final Outcome NONE = new Outcome(RuleAction.NONE, Collections.<String>emptyList());

        private final RuleAction action;
        private final List<String> hits;

        Outcome(RuleAction action, List<String> hits) {
            this.action = action;
            this.hits = Collections.unmodifiableList(hits);
        }

        public RuleAction action() {
            return action;
        }

        public List<String> hits() {
            return hits;
        }

        public boolean blocks() {
            return action == RuleAction.BLOCK;
        }

        public boolean warns() {
            return action == RuleAction.WARN;
        }
    }
}
