package gg.modl.backend.ai.probe;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.SpeakerHandles;
import gg.modl.backend.ai.model.AiCompletionRequest;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.prompt.ModerationSchema;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiProbeSample {
    static final String SAMPLE_TYPE_ID = "1";
    private static final AIPunishmentConfig SAMPLE_RULE = AIPunishmentConfig.builder()
        .id(SAMPLE_TYPE_ID)
        .name("Chat Abuse")
        .aiDescription("Spamming, excessive profanity or abusive language")
        .enabled(true)
        .build();
    private static final ReportEvidence SAMPLE_EVIDENCE = new ReportEvidence(List.of(
        new ChatLineEvidence("L1", 0, 0L, SpeakerHandles.SUBJECT, "Good game everyone, see you tomorrow"),
        new ChatLineEvidence("L2", 1, 0L, "P2", "Thanks, you too")));

    private final ModerationPromptBuilder promptBuilder;

    public AiCompletionRequest request(int maxOutputTokens) {
        ModerationPromptBuilder.ModerationPrompt prompt = promptBuilder.buildModerationPrompt(SAMPLE_EVIDENCE, List.of(SAMPLE_RULE));
        return new AiCompletionRequest(prompt.systemInstruction(), prompt.userContent(),
            ModerationSchema.forTypes(prompt.typeIds()), maxOutputTokens);
    }

    public List<String> typeIds() {
        return List.of(SAMPLE_TYPE_ID);
    }

    public ReportEvidence evidence() {
        return SAMPLE_EVIDENCE;
    }
}
