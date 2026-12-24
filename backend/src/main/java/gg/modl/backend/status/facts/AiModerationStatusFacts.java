package gg.modl.backend.status.facts;

import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.status.StatusContributor;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusItem;
import gg.modl.backend.status.StatusSection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiModerationStatusFacts implements StatusContributor {
    private final InstanceContext instanceContext;
    private final AiConnections connections;
    private final AIModerationSettingsService moderationSettings;
    private final AiPunishmentEligibility eligibility;
    private final LiveModerationSettingsStore liveSettings;
    private final LiveEscalator escalator;

    @Override
    public StatusSection section() {
        return StatusSection.AI;
    }

    @Override
    public List<StatusFact> facts() {
        Server server = instanceContext.instance();
        AIModerationSettings settings = moderationSettings.getAIModerationSettings(server);
        List<String> readers = readers(settings);
        if (readers.isEmpty()) {
            return List.of(StatusItem.AI_PUNISHMENT_TYPES.ok("off"));
        }
        int offered = eligibility.offered(server, settings).size();
        return List.of(offered > 0 ? StatusItem.AI_PUNISHMENT_TYPES.ok(String.valueOf(offered))
            : StatusItem.AI_PUNISHMENT_TYPES.warning("none, so AI skips " + String.join(" and ", readers)));
    }

    private List<String> readers(AIModerationSettings settings) {
        List<String> readers = new ArrayList<>();
        if (settings.isEnableAIReview() && connections.state().ready().isPresent()) {
            readers.add("reports");
        }
        if (escalatesLiveFlags(liveSettings.current())) {
            readers.add("live flags");
        }
        return readers;
    }

    private boolean escalatesLiveFlags(LiveModerationSettings live) {
        return live.escalation().enabled() && Arrays.stream(EpisodeSource.values()).anyMatch(live::opensEpisodes) && escalator.available();
    }
}
