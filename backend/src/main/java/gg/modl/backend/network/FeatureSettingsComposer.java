package gg.modl.backend.network;

import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class FeatureSettingsComposer implements FeatureSettingsSource {
    private final List<FeatureSettingsContributor> contributors;

    public FeatureSettingsComposer(List<FeatureSettingsContributor> contributors) {
        this.contributors = List.copyOf(contributors);
    }

    @Override
    public FeatureSettingsEvent current() {
        FeatureSettingsEvent.Builder settings = FeatureSettingsEvent.newBuilder();
        contributors.forEach(contributor -> contributor.contribute(settings));
        return settings.build();
    }
}
