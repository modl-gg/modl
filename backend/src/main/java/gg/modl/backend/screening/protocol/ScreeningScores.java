package gg.modl.backend.screening.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;

final class ScreeningScores {
    private ScreeningScores() {
    }

    static Map<String, Double> read(JsonNode node) {
        Map<String, Double> scores = new LinkedHashMap<>();
        node.properties().forEach(entry -> {
            if (entry.getValue().isNumber()) {
                double value = entry.getValue().asDouble();
                if (value >= 0 && value <= 1) {
                    scores.put(entry.getKey(), value);
                }
            }
        });
        return Map.copyOf(scores);
    }
}
