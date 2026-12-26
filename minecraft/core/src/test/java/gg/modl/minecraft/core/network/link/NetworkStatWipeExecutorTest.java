package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.service.sync.StatWipeConditions;
import gg.modl.minecraft.core.service.sync.StatWipeOutcome;
import gg.modl.proto.modl.v1.NetworkMember;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStatWipeExecutorTest {
    private final NetworkRoster roster = new NetworkRoster();
    private final List<RealtimeEnvelope> sent = new ArrayList<>();
    private final List<StatWipeOutcome> outcomes = new ArrayList<>();

    @Test
    void withMembersTheWipeIsHandedToThemAndNotAcknowledgedHere() {
        roster.replace(roster("lobby"));
        NetworkStatWipeExecutor executor = new NetworkStatWipeExecutor(roster, sent::add);

        executor.executeStatWipe("Steve", "0f8fad5b-d9cb-469f-a165-70867728950e", "p1", (outcome, server) -> outcomes.add(outcome));

        assertEquals(1, sent.size());
        assertEquals("p1", sent.get(0).getStatWipePush().getStatWipes(0).getPunishmentId());
        assertEquals(StatWipeOutcome.DELEGATED, outcomes.get(0));
    }

    @Test
    void withoutMembersNothingIsSentAndTheWipeIsRetriedAtTheNextLogin() {
        NetworkStatWipeExecutor executor = new NetworkStatWipeExecutor(roster, sent::add);

        executor.executeStatWipe("Steve", "uuid", "p1", (outcome, server) -> outcomes.add(outcome));

        assertTrue(sent.isEmpty());
        assertEquals(StatWipeOutcome.UNREACHABLE, outcomes.get(0));
    }

    @Test
    void aSendThatFailsReachedNoServerAlthoughTheRosterStillListsOne() {
        roster.replace(roster("lobby"));
        NetworkStatWipeExecutor executor = new NetworkStatWipeExecutor(roster, envelope -> false);

        executor.executeStatWipe("Steve", "uuid", "p1", (outcome, server) -> outcomes.add(outcome));

        assertEquals(StatWipeOutcome.UNREACHABLE, outcomes.get(0));
    }

    @Test
    void theConditionsOfAnAttemptChangeWhenTheServersBehindTheProxyChange() {
        NetworkStatWipeExecutor executor = new NetworkStatWipeExecutor(roster, sent::add);
        StatWipeConditions withoutMembers = executor.attemptConditions();

        roster.replace(roster("lobby"));
        StatWipeConditions withLobby = executor.attemptConditions();
        roster.replace(roster("Lobby"));

        assertEquals(StatWipeConditions.NO_SERVERS, withoutMembers);
        assertNotEquals(withoutMembers, withLobby);
        assertEquals(withLobby, executor.attemptConditions());
        roster.clear();
        assertEquals(withoutMembers, executor.attemptConditions());
    }

    static NetworkRosterEvent roster(String... names) {
        NetworkRosterEvent.Builder roster = NetworkRosterEvent.newBuilder();
        for (String name : names) {
            roster.addMembers(NetworkMember.newBuilder().setName(name).setRole(ServerRole.SERVER_ROLE_MEMBER));
        }
        return roster.build();
    }
}
