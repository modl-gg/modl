package gg.modl.voice.recording;

import org.jspecify.annotations.Nullable;

final class PlanOutcome {
    private final @Nullable ClipPlan plan;
    private final VoiceCapture.@Nullable Refusal refusal;

    private PlanOutcome(@Nullable ClipPlan plan, VoiceCapture.@Nullable Refusal refusal) {
        this.plan = plan;
        this.refusal = refusal;
    }

    static PlanOutcome planned(ClipPlan plan) {
        return new PlanOutcome(plan, null);
    }

    static PlanOutcome refused(VoiceCapture.Refusal refusal) {
        return new PlanOutcome(null, refusal);
    }

    @Nullable ClipPlan plan() {
        return plan;
    }

    VoiceCapture.Refusal refusal() {
        VoiceCapture.Refusal reason = refusal;
        if (reason == null) throw new IllegalStateException("The clip was planned");
        return reason;
    }
}
