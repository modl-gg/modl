package gg.modl.backend.network;

import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import org.jspecify.annotations.Nullable;

final class FeatureSettingsSections {
    private FeatureSettingsSections() {
    }

    static FeatureSettingsEvent newest(@Nullable FeatureSettingsEvent known, FeatureSettingsEvent candidate) {
        if (known == null) {
            return candidate;
        }
        FeatureSettingsEvent.Builder merged = known.toBuilder();
        if (candidate.hasReplays() && (!known.hasReplays() || candidate.getVersion() >= known.getVersion())) {
            merged.setVersion(candidate.getVersion()).setReplays(candidate.getReplays());
        }
        if (candidate.hasVoice() && (!known.hasVoice() || candidate.getVoice().getVersion() >= known.getVoice().getVersion())) {
            merged.setVoice(candidate.getVoice());
        }
        if (candidate.hasLive() && (!known.hasLive() || candidate.getLive().getVersion() >= known.getLive().getVersion())) {
            merged.setLive(candidate.getLive());
        }
        return merged.build();
    }
}
