package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.livemoderation.repository.EpisodeSource;
import java.util.Objects;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;

public record LiveModerationSettings(
    LiveChatMode chatMode,
    LiveVoiceMode voiceMode,
    @Nullable Long choiceMadeAt,
    LiveRuleDocument rules,
    LiveScreenPolicy screen,
    LiveEscalationPolicy escalation,
    LiveOutcomePolicy outcomes,
    LiveRaidPolicy raid,
    LiveVoicePolicy voice
) {
    public static final LiveModerationSettings DEFAULTS = new LiveModerationSettings(LiveChatMode.OFF, LiveVoiceMode.OFF, null,
        LiveRuleDocument.DEFAULTS, LiveScreenPolicy.DEFAULTS, LiveEscalationPolicy.DEFAULTS, LiveOutcomePolicy.DEFAULTS,
        LiveRaidPolicy.DEFAULTS, LiveVoicePolicy.DEFAULTS);

    public LiveModerationSettings {
        chatMode = Objects.requireNonNullElse(chatMode, LiveChatMode.OFF);
        voiceMode = Objects.requireNonNullElse(voiceMode, LiveVoiceMode.OFF);
        rules = Objects.requireNonNullElse(rules, LiveRuleDocument.DEFAULTS);
        screen = Objects.requireNonNullElse(screen, LiveScreenPolicy.DEFAULTS);
        escalation = Objects.requireNonNullElse(escalation, LiveEscalationPolicy.DEFAULTS);
        outcomes = Objects.requireNonNullElse(outcomes, LiveOutcomePolicy.DEFAULTS);
        raid = Objects.requireNonNullElse(raid, LiveRaidPolicy.DEFAULTS);
        voice = Objects.requireNonNullElse(voice, LiveVoicePolicy.DEFAULTS);
    }

    public boolean opensEpisodes(EpisodeSource source) {
        return switch (source) {
            case CHAT -> chatMode.opensEpisodes();
            case VOICE -> voiceMode.opensEpisodes();
        };
    }

    public OptionalInt actMinutes(String outcomeTarget) {
        if (!chatMode.mayAct()) {
            return OptionalInt.empty();
        }
        return outcomes.ruleFor(outcomeTarget)
            .filter(rule -> rule.mode() == LiveOutcomeMode.ACT)
            .map(LiveOutcomePolicy.OutcomeRule::maxMinutes)
            .map(OptionalInt::of)
            .orElseGet(OptionalInt::empty);
    }

    public LiveModerationSettings withOutcomes(LiveOutcomePolicy changed) {
        return new LiveModerationSettings(chatMode, voiceMode, choiceMadeAt, rules, screen, escalation, changed, raid, voice);
    }
}
