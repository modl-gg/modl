package gg.modl.minecraft.core.chat.live;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.RuleAction;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.chat.rules.SpamGuard;
import gg.modl.chat.rules.SpeakerContext;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class LiveChatRules {
    private final AtomicReference<@Nullable Loaded> loaded = new AtomicReference<>();
    private final SpamGuard spamGuard = new SpamGuard();
    private final Map<UUID, List<String>> heldHits = new ConcurrentHashMap<>();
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
        heldHits.remove(speaker);
        firstSeen.remove(speaker);
    }

    public void hold(UUID speaker, List<String> hits) {
        if (hits.isEmpty()) {
            heldHits.remove(speaker);
        } else {
            heldHits.put(speaker, hits);
        }
    }

    public List<String> takeHeld(UUID speaker) {
        List<String> held = heldHits.remove(speaker);
        return held != null ? held : Collections.<String>emptyList();
    }

    public Outcome evaluate(UUID speaker, String message) {
        Loaded current = loaded.get();
        if (current == null) return Outcome.NONE;
        SpeakerContext context = SpeakerContext.of(spamGuard.historyOf(speaker), System.currentTimeMillis());
        Long seen = firstSeen.get(speaker);
        RuleVerdict verdict = current.engine.evaluate(seen != null ? context.withFirstSeen(seen) : context, message);
        return new Outcome(verdict.action(), verdict.loggedHitIds());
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
