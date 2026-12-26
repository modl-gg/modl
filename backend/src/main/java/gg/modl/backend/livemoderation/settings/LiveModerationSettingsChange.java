package gg.modl.backend.livemoderation.settings;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder
public record LiveModerationSettingsChange(
    @Nullable LiveChatMode chatMode,
    @Nullable LiveVoiceMode voiceMode,
    @Nullable LiveRuleDocument rules,
    @Nullable LiveScreenPolicy screen,
    @Nullable LiveEscalationPolicy escalation,
    @Nullable LiveOutcomePolicy outcomes,
    @Nullable LiveRaidPolicy raid,
    @Nullable LiveVoicePolicy voice
) {
    public LiveModerationSettings appliedTo(LiveModerationSettings current, long nowMillis) {
        boolean choosesMode = chatMode != null || voiceMode != null;
        return new LiveModerationSettings(
            chatMode != null ? chatMode : current.chatMode(),
            voiceMode != null ? voiceMode : current.voiceMode(),
            choosesMode ? Long.valueOf(nowMillis) : current.choiceMadeAt(),
            rules != null ? rules : current.rules(),
            screen != null ? current.screen().changedBy(screen) : current.screen(),
            escalation != null ? escalation : current.escalation(),
            outcomes != null ? outcomes : current.outcomes(),
            raid != null ? raid : current.raid(),
            voice != null ? voice : current.voice());
    }
}
