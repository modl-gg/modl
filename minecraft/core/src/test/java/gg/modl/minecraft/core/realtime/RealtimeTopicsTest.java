package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.proto.modl.v1.Topic;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealtimeTopicsTest {
    private static final String RETIRED_PRESENCE_TOPIC = "TOPIC_MINECRAFT_PRESENCE";

    @Test
    void grantsPermissionAndPunishmentTypeTopics() {
        StartupResponse response = response(
                Topic.TOPIC_MINECRAFT_PERMISSIONS.name(),
                Topic.TOPIC_MINECRAFT_PUNISHMENT_TYPES.name()
        );

        assertFalse(RealtimeTopics.syncTopicsGrantedBy(response).isEmpty());
    }

    @Test
    void doesNotGrantTheRetiredPresenceTopicEvenWhenStartupProvidesServerInstanceId() {
        StartupResponse response = responseWithInstance("instance-1", RETIRED_PRESENCE_TOPIC);

        assertTrue(RealtimeTopics.syncTopicsGrantedBy(response).isEmpty());
    }

    @Test
    void doesNotGrantTheRetiredPresenceTopicWithoutServerInstanceId() {
        StartupResponse response = response(RETIRED_PRESENCE_TOPIC);

        assertTrue(RealtimeTopics.syncTopicsGrantedBy(response).isEmpty());
    }

    @Test
    void grantsNothingWhenTheBackendDisablesRealtime() {
        StartupResponse response = new StartupResponse(null, null, null, false, 1,
                Collections.singletonList(Topic.TOPIC_MINECRAFT_PERMISSIONS.name()));

        assertTrue(RealtimeTopics.syncTopicsGrantedBy(response).isEmpty());
        assertTrue(RealtimeTopics.syncTopicsGrantedBy(null).isEmpty());
    }

    @Test
    void keepsTheStartupOrderAndSkipsUnknownNames() {
        StartupResponse response = response(
                Topic.TOPIC_MINECRAFT_STAFF_2FA.name(), "TOPIC_UNKNOWN", " ",
                Topic.TOPIC_MINECRAFT_PERMISSIONS.name());

        assertEquals(Arrays.asList(Topic.TOPIC_MINECRAFT_STAFF_2FA, Topic.TOPIC_MINECRAFT_PERMISSIONS),
                new ArrayList<>(RealtimeTopics.syncTopicsGrantedBy(response)));
    }

    @Test
    void theUpdateTopicIsAskedForOnlyWhereAHubRuns() {
        List<String> granted = Collections.singletonList(Topic.TOPIC_MINECRAFT_SERVER_UPDATE.name());
        StartupResponse withHub = new StartupResponse(null, null, null, true, 1, granted, true);
        StartupResponse withoutHub = new StartupResponse(null, null, null, true, 1, granted, false);

        assertEquals(Collections.singleton(Topic.TOPIC_MINECRAFT_SERVER_UPDATE), RealtimeTopics.serverUpdateTopicsGrantedBy(withHub));
        assertTrue(RealtimeTopics.serverUpdateTopicsGrantedBy(withoutHub).isEmpty());
        assertTrue(RealtimeTopics.syncTopicsGrantedBy(withHub).isEmpty());
    }

    @Test
    void aSyncTopicIsNeverANetworkTopic() {
        StartupResponse response = response(Topic.TOPIC_NETWORK_ROSTER.name());

        assertTrue(RealtimeTopics.syncTopicsGrantedBy(response).isEmpty());
    }

    @Test
    void aStandaloneCoreAsksOnlyForTheVoiceTopicOfItsOwnPlayers() {
        StartupResponse response = hubResponse(Topic.TOPIC_NETWORK_VOICE.name(), Topic.TOPIC_NETWORK_MEMBER_ACTIONS.name(),
                Topic.TOPIC_MINECRAFT_PERMISSIONS.name());

        assertEquals(Collections.singleton(Topic.TOPIC_NETWORK_VOICE), RealtimeTopics.hostedCaptureTopicsGrantedBy(response));
        assertTrue(RealtimeTopics.hostedCaptureTopicsGrantedBy(hubResponse(Topic.TOPIC_MINECRAFT_PERMISSIONS.name())).isEmpty());
    }

    @Test
    void bothSidesOfTheModerationStateAskForPages() {
        StartupResponse response = hubResponse(Topic.TOPIC_NETWORK_MODERATION_PAGES.name());

        assertEquals(Collections.singleton(Topic.TOPIC_NETWORK_MODERATION_PAGES), RealtimeTopics.coreNetworkTopicsGrantedBy(response));
        assertEquals(Collections.singleton(Topic.TOPIC_NETWORK_MODERATION_PAGES), RealtimeTopics.memberNetworkTopicsGrantedBy(response));
        assertTrue(RealtimeTopics.hostedCaptureTopicsGrantedBy(response).isEmpty());
    }

    private StartupResponse hubResponse(String... topics) {
        return new StartupResponse(null, null, "instance-1", true, 1, Arrays.asList(topics), true);
    }

    private StartupResponse response(String... topics) {
        return responseWithInstance(null, topics);
    }

    private StartupResponse responseWithInstance(String serverInstanceId, String... topics) {
        return new StartupResponse(null, null, serverInstanceId, true, 1,
                topics == null ? Collections.emptyList() : Arrays.asList(topics));
    }
}
