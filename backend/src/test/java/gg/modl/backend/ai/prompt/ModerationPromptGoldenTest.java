package gg.modl.backend.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.VoiceLineEvidence;
import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ModerationPromptGoldenTest {
    private static final String GOLDEN = "/golden/moderation-prompt.txt";
    private static final Pattern NONCE = Pattern.compile("(UNTRUSTED_EVIDENCE:)[0-9a-f]{32}(===)");
    private static final String USER_CONTENT = "\n=== user content ===\n";
    private static final long START = 1_780_000_000_000L;

    @Test
    void thePromptIsPinned() throws IOException {
        ModerationPromptBuilder.ModerationPrompt prompt = new ModerationPromptBuilder().buildModerationPrompt(evidence(), List.of(
            AIPunishmentConfig.builder().id("7").name("Anti-Social").aiDescription("Harassing or threatening players").enabled(true).build(),
            AIPunishmentConfig.builder().id("6").name("Chat Abuse").enabled(true).build()));
        String current = withoutNonce(prompt.systemInstruction()) + USER_CONTENT + withoutNonce(prompt.userContent()) + "\n";

        assertThat(current)
            .withFailMessage(() -> "The moderation prompt changed. When the change is deliberate, replace src/test/resources"
                + GOLDEN + " with:\n" + current)
            .isEqualTo(golden());
    }

    private static ReportEvidence evidence() {
        VoiceSegmentTrust uncertain = new VoiceSegmentTrust(true, false, false, true, null, false, false);
        return new ReportEvidence(List.of(
            new ChatLineEvidence("L1", 0, START, "P2", "you are bad at this"),
            new ChatLineEvidence("L2", 1, START + 4_000L, "P1", "shut up \"idiot\""),
            new VoiceLineEvidence("L3", "clip-1", "speaker-1", "line-2", START + 9_500L, START + 11_000L, "P1", "go away", uncertain)));
    }

    private static String withoutNonce(String text) {
        return NONCE.matcher(text).replaceAll("$1<nonce>$2");
    }

    private static String golden() throws IOException {
        try (InputStream input = Objects.requireNonNull(ModerationPromptGoldenTest.class.getResourceAsStream(GOLDEN), GOLDEN)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
