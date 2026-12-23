package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.settings.data.AIModerationSettings;

public final class AutomatedActionRule {
    public static final double CONFIDENCE_THRESHOLD = 0.85;

    private AutomatedActionRule() {
    }

    public static boolean permits(ModerationVerdict verdict, AIModerationSettings settings) {
        AIAnalysisResult result = verdict.result();
        Double confidence = result.getConfidence();
        if (!result.hasViolation() || result.isUnverified() || confidence == null || confidence < CONFIDENCE_THRESHOLD) {
            return false;
        }
        if (verdict.evidence().hasVoice()) {
            return settings.isAllowAutomatedActionsFromVoice() && verdict.quotesActionGradeSubjectVoice();
        }
        return verdict.quotesSubjectChat();
    }
}
