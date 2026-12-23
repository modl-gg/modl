package gg.modl.backend.status.facts;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.network.FeatureStatus;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusLevel;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class VoiceStatusFactsTest {
    @Test
    void withoutAVoicePluginAnywhereBothItemsSayNone() {
        List<StatusFact> facts = facts(session("lobby", null), session("proxy", voice(false, false)));

        assertThat(facts).extracting(StatusFact::value).containsExactly("none", "off");
        assertThat(facts).extracting(StatusFact::level).containsOnly(StatusLevel.OK);
    }

    @Test
    void eachServerNamesItsPluginsAndAServerThatCannotEnforceMutesIsAWarning() {
        List<StatusFact> facts = facts(
            session("survival", voice(false, true, plugin(VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE, "2.1.17")).toBuilder()
                .setVoiceMutesActive(false).build()),
            session("lobby", voice(true, false, plugin(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT, "2.6.27"))));

        assertThat(facts.get(0).value())
            .isEqualTo("lobby: Simple Voice Chat 2.6.27; survival: Plasmo Voice 2.1.17, mutes not enforced");
        assertThat(facts.get(0).level()).isEqualTo(StatusLevel.WARNING);
        assertThat(facts.get(1).value()).isEqualTo("on at survival");
    }

    @Test
    void aPluginKindThisBackendDoesNotKnowIsNamedAsUnknown() {
        List<StatusFact> facts = facts(session("lobby", voice(true, false,
            VoicePlugin.newBuilder().setKindValue(99).setVersion("1.0").build())));

        assertThat(facts.get(0).value()).isEqualTo("lobby: unknown voice plugin 1.0");
    }

    private static List<StatusFact> facts(LiveNetworkSession... sessions) {
        return new VoiceStatusFacts(new LiveNetworkView() {
            @Override
            public List<LiveNetworkSession> sessions() {
                return List.of(sessions);
            }

            @Override
            public Set<String> connectedKeyIds() {
                return Set.of();
            }
        }).facts();
    }

    private static LiveNetworkSession session(String name, @Nullable VoiceFeatureStatus voice) {
        return new LiveNetworkSession(name + "-instance", name, ServerRole.SERVER_ROLE_MEMBER, name, "3.0.0", 0, Instant.EPOCH,
            List.of(), new FeatureStatus(false, false, false, List.of(), 0, voice));
    }

    private static VoiceFeatureStatus voice(boolean mutes, boolean evidence, VoicePlugin... plugins) {
        return VoiceFeatureStatus.newBuilder().setVoiceMutesActive(mutes || plugins.length > 0).setVoiceEvidenceActive(evidence)
            .addAllDetectedVoicePlugins(List.of(plugins)).build();
    }

    private static VoicePlugin plugin(VoicePluginKind kind, String version) {
        return VoicePlugin.newBuilder().setKind(kind).setVersion(version).build();
    }
}
