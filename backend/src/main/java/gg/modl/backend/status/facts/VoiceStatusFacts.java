package gg.modl.backend.status.facts;

import gg.modl.backend.network.FeatureStatus;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.status.StatusContributor;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusItem;
import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class VoiceStatusFacts implements StatusContributor {
    private static final String RECORDING_AT = "on at ";

    private final LiveNetworkView network;

    public VoiceStatusFacts(LiveNetworkView network) {
        this.network = network;
    }

    @Override
    public Set<StatusItem> items() {
        return Set.of(StatusItem.VOICE_PLUGINS, StatusItem.VOICE_EVIDENCE);
    }

    @Override
    public List<StatusFact> facts() {
        List<ServerVoice> servers = network.sessions().stream()
            .sorted(Comparator.comparing(LiveNetworkSession::name).thenComparing(LiveNetworkSession::instanceId))
            .flatMap(session -> ServerVoice.of(session).stream())
            .filter(server -> server.voice().getDetectedVoicePluginsCount() > 0)
            .sorted(Comparator.comparing(server -> server.voice().getVoiceMutesActive()))
            .toList();
        return List.of(pluginsFact(servers), evidenceFact(servers));
    }

    private static StatusFact pluginsFact(List<ServerVoice> servers) {
        if (servers.isEmpty()) {
            return StatusItem.VOICE_PLUGINS.ok("none");
        }
        List<String> described = new ArrayList<>();
        boolean unenforced = false;
        for (ServerVoice server : servers) {
            VoiceFeatureStatus voice = server.voice();
            String plugins = voice.getDetectedVoicePluginsList().stream()
                .map(VoiceStatusFacts::pluginName)
                .collect(Collectors.joining(", "));
            String mutes = voice.getVoiceMutesActive() ? "" : ", mutes not enforced";
            unenforced |= !voice.getVoiceMutesActive();
            described.add(server.name() + ": " + plugins + mutes);
        }
        String value = ListedValues.of(described, "; ", StatusFact.MAX_VALUE_LENGTH);
        return unenforced ? StatusItem.VOICE_PLUGINS.warning(value) : StatusItem.VOICE_PLUGINS.ok(value);
    }

    private static StatusFact evidenceFact(List<ServerVoice> servers) {
        List<String> recording = servers.stream()
            .filter(server -> server.voice().getVoiceEvidenceActive())
            .map(ServerVoice::name)
            .toList();
        return StatusItem.VOICE_EVIDENCE.ok(recording.isEmpty() ? "off" : RECORDING_AT
            + ListedValues.of(recording, ", ", StatusFact.MAX_VALUE_LENGTH - RECORDING_AT.length()));
    }

    private static String pluginName(VoicePlugin plugin) {
        String name = displayName(plugin.getKind());
        return plugin.getVersion().isEmpty() ? name : name + " " + plugin.getVersion();
    }

    static String displayName(VoicePluginKind kind) {
        return switch (kind) {
            case VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT -> "Simple Voice Chat";
            case VOICE_PLUGIN_KIND_PLASMO_VOICE -> "Plasmo Voice";
            case VOICE_PLUGIN_KIND_UNSPECIFIED, UNRECOGNIZED -> "unknown voice plugin";
        };
    }

    private record ServerVoice(String name, VoiceFeatureStatus voice) {
        static Optional<ServerVoice> of(LiveNetworkSession session) {
            FeatureStatus features = session.features();
            VoiceFeatureStatus voice = features == null ? null : features.voice();
            return voice == null ? Optional.empty() : Optional.of(new ServerVoice(session.name(), voice));
        }
    }
}
