package gg.modl.backend.ai.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.settings.data.AIModerationSettings;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AutomatedActionRuleTest {
    private static final VoiceSegmentTrust ACTION_GRADE = new VoiceSegmentTrust(true, true, true, false, 0.1, false, false);
    private static final ChatLineEvidence SUBJECT_CHAT = new ChatLineEvidence("L1", 0, 0L, SpeakerHandles.SUBJECT, "bad chat");
    private static final ChatLineEvidence OTHER_CHAT = new ChatLineEvidence("L2", 1, 0L, "P2", "bad chat too");

    @Test
    void aConfidentQuotedChatViolationActs() {
        assertThat(AutomatedActionRule.permits(verdict(0.85, List.of(SUBJECT_CHAT), SUBJECT_CHAT), settings(false))).isTrue();
    }

    @Test
    void lowConfidenceUnverifiedOrNoViolationNeverActs() {
        assertThat(AutomatedActionRule.permits(verdict(0.84, List.of(SUBJECT_CHAT), SUBJECT_CHAT), settings(true))).isFalse();
        AIAnalysisResult unverified = result(0.99).toBuilder().unverified(true).build();
        assertThat(AutomatedActionRule.permits(new ModerationVerdict(unverified, List.of(), evidence(SUBJECT_CHAT)), settings(true)))
            .isFalse();
        AIAnalysisResult none = AIAnalysisResult.builder().analysis("fine").createdAt(Instant.EPOCH).rawResponse("{}").confidence(0.99)
            .build();
        assertThat(AutomatedActionRule.permits(new ModerationVerdict(none, List.of(), evidence(SUBJECT_CHAT)), settings(true)))
            .isFalse();
    }

    @Test
    void aQuoteOfAnotherSpeakerNeverActs() {
        assertThat(AutomatedActionRule.permits(verdict(0.99, List.of(OTHER_CHAT), SUBJECT_CHAT, OTHER_CHAT), settings(true))).isFalse();
    }

    @Test
    void voiceEvidenceActsOnlyWithTheVoiceSwitchAndAnActionGradeSubjectQuote() {
        VoiceLineEvidence voice = voice(SpeakerHandles.SUBJECT, ACTION_GRADE);

        assertThat(AutomatedActionRule.permits(verdict(0.9, List.of(voice), voice), settings(true))).isTrue();
        assertThat(AutomatedActionRule.permits(verdict(0.9, List.of(voice), voice), settings(false))).isFalse();
        assertThat(AutomatedActionRule.permits(verdict(0.9, List.of(voice(SpeakerHandles.SUBJECT, ACTION_GRADE)),
            voice(SpeakerHandles.SUBJECT, ACTION_GRADE)), settings(true))).isTrue();
        assertThat(AutomatedActionRule.permits(verdict(0.9, List.of(voice("P2", ACTION_GRADE)), voice("P2", ACTION_GRADE)),
            settings(true))).isFalse();
    }

    @Test
    void mixedEvidenceFollowsTheVoiceRuleEvenForAChatQuote() {
        VoiceLineEvidence voice = voice(SpeakerHandles.SUBJECT, ACTION_GRADE);

        assertThat(AutomatedActionRule.permits(verdict(0.95, List.of(SUBJECT_CHAT), SUBJECT_CHAT, voice), settings(true))).isFalse();
        assertThat(AutomatedActionRule.permits(verdict(0.95, List.of(SUBJECT_CHAT, voice), SUBJECT_CHAT, voice), settings(true)))
            .isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"upload", "timestamps", "probability", "model", "noSpeech", "noSpeechMissing", "hints"})
    void eachVoiceTrustConditionIsRequired(String failing) {
        VoiceLineEvidence voice = voice(SpeakerHandles.SUBJECT, trustFailing(failing));

        assertThat(AutomatedActionRule.permits(verdict(0.99, List.of(voice), voice), settings(true))).isFalse();
    }

    private static VoiceSegmentTrust trustFailing(String condition) {
        return new VoiceSegmentTrust(
            !"upload".equals(condition),
            !"timestamps".equals(condition),
            !"probability".equals(condition),
            "model".equals(condition),
            noSpeech(condition),
            false,
            "hints".equals(condition));
    }

    @Nullable
    private static Double noSpeech(String condition) {
        return switch (condition) {
            case "noSpeech" -> 0.5;
            case "noSpeechMissing" -> null;
            default -> 0.2;
        };
    }

    private static VoiceLineEvidence voice(String speaker, VoiceSegmentTrust trust) {
        return new VoiceLineEvidence("L9", "clip", "speaker", "line-2", 0L, 1_000L, speaker, "spoken words", trust);
    }

    private static ModerationVerdict verdict(double confidence, List<EvidenceLine> quoted, EvidenceLine... lines) {
        return new ModerationVerdict(result(confidence), quoted, evidence(lines));
    }

    private static ReportEvidence evidence(EvidenceLine... lines) {
        return new ReportEvidence(new ArrayList<>(List.of(lines)));
    }

    private static AIAnalysisResult result(double confidence) {
        return AIAnalysisResult.builder()
            .analysis("violation")
            .suggestedAction(new AIAnalysisResult.SuggestedAction(6, "regular"))
            .createdAt(Instant.EPOCH)
            .rawResponse("{}")
            .confidence(confidence)
            .build();
    }

    private static AIModerationSettings settings(boolean voiceActions) {
        return AIModerationSettings.builder()
            .enableAIReview(true)
            .enableAutomatedActions(true)
            .allowAutomatedActionsFromVoice(voiceActions)
            .build();
    }
}
