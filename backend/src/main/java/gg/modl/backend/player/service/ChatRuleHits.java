package gg.modl.backend.player.service;

import java.util.List;
import java.util.regex.Pattern;

final class ChatRuleHits {
    static final int MAX_HITS = 8;
    private static final Pattern LOGGED_ID = Pattern.compile("^(term|regex|heuristic):[A-Za-z0-9_-]{1,36}$");

    private ChatRuleHits() {
    }

    static List<String> valid(List<String> requested) {
        return requested.stream()
            .filter(hit -> LOGGED_ID.matcher(hit).matches())
            .distinct()
            .limit(MAX_HITS)
            .toList();
    }
}
