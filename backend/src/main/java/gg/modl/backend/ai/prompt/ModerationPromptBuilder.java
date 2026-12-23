package gg.modl.backend.ai.prompt;

import gg.modl.backend.ai.analysis.EvidenceLine;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.SpeakerHandles;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ModerationPromptBuilder {
    static final int MAX_EVIDENCE_CHARACTERS = 32_000;
    static final String EPISODE_PREFIX = "E";
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final SecureRandom NONCE_RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.shared();

    public ModerationPrompt buildModerationPrompt(ReportEvidence evidence, List<AIPunishmentConfig> offeredTypes) {
        Markers markers = Markers.fresh();
        List<AIPunishmentConfig> types = sorted(offeredTypes);
        List<String> typeIds = types.stream().map(AIPunishmentConfig::getId).toList();
        ReportEvidence sent = withinBudget(evidence, MAX_EVIDENCE_CHARACTERS);

        String userContent = markers.wrap(JSON.writeValueAsString(payload(sent.lines(), origin(sent))));
        String systemInstruction = rules(types)
            + "\n\n"
            + DefaultPrompts.UNTRUSTED_DATA_DIRECTIVE.formatted(markers.begin(), markers.end())
            + "\n\n"
            + DefaultPrompts.OUTPUT_FORMAT.formatted(quoted(typeIds));

        return new ModerationPrompt(systemInstruction, userContent, typeIds, sent);
    }

    public EpisodesPrompt buildEpisodesPrompt(List<ReportEvidence> episodes, List<AIPunishmentConfig> offeredTypes) {
        Markers markers = Markers.fresh();
        List<AIPunishmentConfig> types = sorted(offeredTypes);
        List<String> typeIds = types.stream().map(AIPunishmentConfig::getId).toList();
        int budget = MAX_EVIDENCE_CHARACTERS / Math.max(1, episodes.size());
        Map<String, ReportEvidence> sent = new LinkedHashMap<>();
        List<Map<String, Object>> payloads = new ArrayList<>();
        for (int index = 0; index < episodes.size(); index++) {
            String episodeId = EPISODE_PREFIX + (index + 1);
            ReportEvidence kept = withinBudget(episodes.get(index), budget);
            sent.put(episodeId, kept);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put(ModerationSchema.EPISODE, episodeId);
            payload.putAll(payload(kept.lines(), origin(kept)));
            payloads.add(payload);
        }
        String userContent = markers.wrap(JSON.writeValueAsString(Map.of("episodes", payloads)));
        String systemInstruction = rules(types)
            + "\n\n"
            + DefaultPrompts.EPISODES
            + "\n\n"
            + DefaultPrompts.UNTRUSTED_DATA_DIRECTIVE.formatted(markers.begin(), markers.end())
            + "\n\n"
            + DefaultPrompts.EPISODES_OUTPUT_FORMAT.formatted(quoted(typeIds));
        return new EpisodesPrompt(systemInstruction, userContent, typeIds, sent);
    }

    private static List<AIPunishmentConfig> sorted(List<AIPunishmentConfig> offeredTypes) {
        return offeredTypes.stream()
            .sorted(Comparator.comparingInt(config -> Integer.parseInt(config.getId())))
            .toList();
    }

    private static String rules(List<AIPunishmentConfig> types) {
        return DefaultPrompts.MINECRAFT.replace("{{PUNISHMENT_TYPES}}", formatPunishmentTypes(types));
    }

    private static String quoted(List<String> typeIds) {
        return typeIds.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(", "));
    }

    private static ReportEvidence withinBudget(ReportEvidence evidence, int characters) {
        long origin = origin(evidence);
        int budget = characters - JSON.writeValueAsString(payload(List.of(), origin)).length();
        Set<String> kept = new HashSet<>();
        budget = keepNewest(evidence.lines(), true, origin, budget, kept);
        keepNewest(evidence.lines(), false, origin, budget, kept);
        return evidence.keeping(kept);
    }

    private static int keepNewest(List<EvidenceLine> lines, boolean bySubject, long origin, int budget, Set<String> kept) {
        int remaining = budget;
        for (int index = lines.size() - 1; index >= 0; index--) {
            EvidenceLine line = lines.get(index);
            if (line.bySubject() != bySubject) {
                continue;
            }
            int cost = JSON.writeValueAsString(entry(line, origin)).length() + 1;
            if (cost > remaining) {
                break;
            }
            remaining -= cost;
            kept.add(line.ref());
        }
        return remaining;
    }

    private static long origin(ReportEvidence evidence) {
        return evidence.lines().stream().mapToLong(EvidenceLine::timeMs).filter(time -> time > 0).min().orElse(0L);
    }

    private static Map<String, Object> payload(List<EvidenceLine> lines, long origin) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("subject", SpeakerHandles.SUBJECT);
        payload.put("lines", lines.stream().map(line -> entry(line, origin)).toList());
        return payload;
    }

    private static Map<String, Object> entry(EvidenceLine line, long origin) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("ref", line.ref());
        entry.put("source", line.source().promptName());
        entry.put("t", line.timeMs() > 0 ? (line.timeMs() - origin) / MILLIS_PER_SECOND : 0L);
        entry.put("speaker", line.speakerHandle());
        entry.put("text", line.text());
        if (line.uncertain()) {
            entry.put("uncertain", true);
        }
        return entry;
    }

    private record Markers(String begin, String end) {
        static Markers fresh() {
            byte[] bytes = new byte[16];
            NONCE_RANDOM.nextBytes(bytes);
            String nonce = HexFormat.of().formatHex(bytes);
            return new Markers("===BEGIN_UNTRUSTED_EVIDENCE:" + nonce + "===", "===END_UNTRUSTED_EVIDENCE:" + nonce + "===");
        }

        String wrap(String json) {
            return begin + "\n" + json + "\n" + end;
        }
    }

    private static String formatPunishmentTypes(List<AIPunishmentConfig> types) {
        return types.stream()
            .map(config -> {
                String description = config.getAiDescription();
                return "%s: (%s) %s".formatted(config.getId(), config.getName(),
                    description != null && !description.isBlank() ? description : config.getName());
            })
            .collect(Collectors.joining("\n"));
    }

    public record ModerationPrompt(String systemInstruction, String userContent, List<String> typeIds, ReportEvidence evidence) {
        public ModerationPrompt {
            typeIds = List.copyOf(typeIds);
        }
    }

    public record EpisodesPrompt(String systemInstruction, String userContent, List<String> typeIds,
                                 Map<String, ReportEvidence> episodes) {
        public EpisodesPrompt {
            typeIds = List.copyOf(typeIds);
            episodes = Collections.unmodifiableMap(new LinkedHashMap<>(episodes));
        }

        public List<String> episodeIds() {
            return List.copyOf(episodes.keySet());
        }
    }
}
