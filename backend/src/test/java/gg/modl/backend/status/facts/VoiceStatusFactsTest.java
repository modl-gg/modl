package gg.modl.backend.status.facts;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.TestCredentials;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
            .isEqualTo("survival: Plasmo Voice 2.1.17, mutes not enforced; lobby: Simple Voice Chat 2.6.27");
        assertThat(facts.get(0).level()).isEqualTo(StatusLevel.WARNING);
        assertThat(facts.get(1).value()).isEqualTo("on at survival");
    }

    @Test
    void aLongListStartsWithTheServersThatCannotEnforceMutesAndCountsTheRest() {
        List<LiveNetworkSession> servers = new ArrayList<>();
        for (int index = 1; index <= 11; index++) {
            servers.add(session("server-%02d".formatted(index), simpleVoiceChat(true)));
        }
        servers.add(session("zone", simpleVoiceChat(false)));

        List<StatusFact> facts = facts(servers.toArray(LiveNetworkSession[]::new));

        String plugins = facts.get(0).value();
        assertThat(plugins).startsWith("zone: Simple Voice Chat 2.6.27, mutes not enforced; server-01: ")
            .hasSizeLessThanOrEqualTo(StatusFact.MAX_VALUE_LENGTH);
        assertThat(facts.get(0).level()).isEqualTo(StatusLevel.WARNING);
        Matcher rest = Pattern.compile(", and (\\d+) more$").matcher(plugins);
        assertThat(rest.find()).isTrue();
        assertThat(plugins.split("; ").length + Integer.parseInt(rest.group(1))).isEqualTo(12);
    }

    @Test
    void theEvidenceListCountsTheServersItLeavesOut() {
        List<LiveNetworkSession> servers = new ArrayList<>();
        for (int index = 1; index <= 40; index++) {
            servers.add(session("server-%02d".formatted(index), voice(true, true,
                plugin(VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE, "2.1.17"))));
        }

        String evidence = facts(servers.toArray(LiveNetworkSession[]::new)).get(1).value();

        assertThat(evidence).startsWith("on at server-01, server-02, ").endsWith(" more").hasSizeLessThanOrEqualTo(StatusFact.MAX_VALUE_LENGTH);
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
        return new LiveNetworkSession(name + "-instance", name, ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member(name), "3.0.0", 0, Instant.EPOCH,
            List.of(), new FeatureStatus(null, voice, false), null);
    }

    private static VoiceFeatureStatus voice(boolean mutes, boolean evidence, VoicePlugin... plugins) {
        return VoiceFeatureStatus.newBuilder().setVoiceMutesActive(mutes || plugins.length > 0).setVoiceEvidenceActive(evidence)
            .addAllDetectedVoicePlugins(List.of(plugins)).build();
    }

    private static VoiceFeatureStatus simpleVoiceChat(boolean mutes) {
        return voice(true, false, plugin(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT, "2.6.27")).toBuilder()
            .setVoiceMutesActive(mutes).build();
    }

    private static VoicePlugin plugin(VoicePluginKind kind, String version) {
        return VoicePlugin.newBuilder().setKind(kind).setVersion(version).build();
    }
}
