package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RuleVerdict {
    public static final int MAX_LOGGED_HITS = 8;

    private static final RuleAction[] LOGGED_ORDER = {RuleAction.BLOCK, RuleAction.WARN, RuleAction.FLAG};

    private final RuleAction action;
    private final List<RuleHit> hits;
    private final NormalizedText normalized;

    RuleVerdict(List<RuleHit> hits, NormalizedText normalized) {
        RuleAction strongest = RuleAction.NONE;
        for (RuleHit hit : hits) {
            strongest = RuleAction.strongest(strongest, hit.action());
        }
        this.action = strongest;
        this.hits = Collections.unmodifiableList(new ArrayList<>(hits));
        this.normalized = normalized;
    }

    public RuleAction action() {
        return action;
    }

    public List<RuleHit> hits() {
        return hits;
    }

    public NormalizedText normalized() {
        return normalized;
    }

    public boolean blocks() {
        return action == RuleAction.BLOCK;
    }

    public @Nullable String outcomeTarget() {
        for (RuleHit hit : hits) {
            String target = hit.outcomeTarget();
            if (hit.action() == action && target != null) {
                return target;
            }
        }
        return null;
    }

    public List<String> loggedHitIds() {
        List<String> ids = new ArrayList<>(Math.min(MAX_LOGGED_HITS, hits.size()));
        for (RuleAction level : LOGGED_ORDER) {
            for (RuleHit hit : hits) {
                if (hit.action() == level && ids.size() < MAX_LOGGED_HITS) {
                    ids.add(hit.loggedId());
                }
            }
        }
        return Collections.unmodifiableList(ids);
    }

    @Override
    public String toString() {
        return action + " " + hits;
    }
}
