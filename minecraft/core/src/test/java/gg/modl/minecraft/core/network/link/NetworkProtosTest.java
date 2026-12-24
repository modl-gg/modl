package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.Freeze;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionKind;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationState;
import gg.modl.minecraft.core.network.StaffSessionState;
import gg.modl.proto.modl.v1.FrozenPlayer;
import gg.modl.proto.modl.v1.MemberActionRequest;
import gg.modl.proto.modl.v1.MemberActionStatus;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkProtosTest {
    private final UUID staff = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @Test
    void aSnapshotSurvivesTheWire() {
        ModerationSnapshot snapshot = new ModerationSnapshot("epoch", 7, new ModerationState(
                Collections.singletonMap(target, new Freeze(staff, 42L)),
                Collections.singletonMap(staff, new StaffSessionState(true, true, target))));

        List<ModerationStateEvent> pages = ModerationStateProtos.pages(snapshot);

        assertEquals(1, pages.size());
        assertEquals(0, pages.get(0).getPageCount());
        assertEquals(snapshot, ModerationStateProtos.fromProto(pages.get(0)));
    }

    @Test
    void aFullStateFitsTheHighestPageCountAndKeepsItsOrder() {
        Map<UUID, Freeze> frozen = new LinkedHashMap<>();
        for (int index = 0; index < ModerationPages.MAX_ENTRIES; index++) frozen.put(UUID.randomUUID(), new Freeze(staff, index));

        List<ModerationStateEvent> pages = ModerationStateProtos.pages(new ModerationSnapshot("epoch", 7,
                new ModerationState(frozen, Collections.singletonMap(staff, new StaffSessionState(true, false, null)))));

        assertEquals(ModerationPages.MAX_PAGES, pages.size());
        List<String> sent = new ArrayList<>();
        for (int page = 0; page < pages.size(); page++) {
            assertEquals(page, pages.get(page).getPage());
            assertEquals(ModerationPages.MAX_PAGES, pages.get(page).getPageCount());
            assertEquals(ModerationPages.PAGE_ENTRIES, pages.get(page).getFrozenCount());
            assertEquals(page == 0 ? 1 : 0, pages.get(page).getStaffCount());
            assertEquals(7, pages.get(page).getRevision());
            for (FrozenPlayer player : pages.get(page).getFrozenList()) sent.add(player.getMinecraftUuid());
        }
        List<String> expected = new ArrayList<>();
        for (UUID player : frozen.keySet()) expected.add(player.toString());
        assertEquals(expected, sent);
    }

    @Test
    void malformedIdsInASnapshotAreDropped() {
        ModerationSnapshot parsed = ModerationStateProtos.fromProto(ModerationStateEvent.newBuilder().setEpoch("e").setRevision(1)
                .addFrozen(FrozenPlayer.newBuilder().setMinecraftUuid("not-a-uuid").setStaffUuid(staff.toString())).build());

        assertTrue(parsed.getState().getFrozen().isEmpty());
    }

    @Test
    void everyActionKindAndOutcomeHasAWireName() {
        for (MemberActionKind kind : MemberActionKind.values()) {
            MemberAction action = kind.isPlayerAction()
                    ? MemberAction.playerAction(kind, staff, target)
                    : MemberAction.proxyCommand("stafflist");
            assertEquals(kind, MemberActionProtos.fromProto(MemberActionProtos.toProto(action)).getKind());
        }
        for (MemberActionOutcome outcome : MemberActionOutcome.values()) {
            assertEquals(outcome, MemberActionProtos.outcomeOf(MemberActionProtos.toResult("r", outcome, null).getStatus()));
        }
        assertEquals(MemberActionOutcome.INVALID, MemberActionProtos.outcomeOf(MemberActionStatus.MEMBER_ACTION_STATUS_UNSPECIFIED));
    }

    @Test
    void theHubStampedIdentityIsReadAndUnknownKindsBecomeNull() {
        MemberAction action = MemberActionProtos.fromProto(MemberActionRequest.newBuilder().setRequestId("r1")
                .setKind(gg.modl.proto.modl.v1.MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH).setActorUuid(staff.toString())
                .setMemberName("lobby").setMemberInstanceId("lobby-1").setProxyCommandGranted(true).build());

        assertEquals("lobby", action.getMemberName());
        assertEquals("lobby-1", action.getMemberInstanceId());
        assertTrue(action.isProxyCommandGranted());
        assertNull(MemberActionProtos.fromProto(MemberActionRequest.newBuilder().setRequestId("r2").build()).getKind());
    }
}
