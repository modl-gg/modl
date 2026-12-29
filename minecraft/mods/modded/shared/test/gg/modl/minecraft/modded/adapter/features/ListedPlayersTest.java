package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.freeze.FreezeCore;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import gg.modl.minecraft.modded.adapter.GameBootstrap;
import gg.modl.minecraft.modded.adapter.compat.TestPlayers;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ListedPlayersTest {
    private final ServerPlayer viewer = TestPlayers.withId(UUID.randomUUID());
    private final ServerPlayer visible = TestPlayers.withId(UUID.randomUUID());
    private final ServerPlayer vanished = TestPlayers.withId(UUID.randomUUID());
    private final StaffModeCore staffMode = mock(StaffModeCore.class);
    private final Visibility visibility = new Visibility();
    private final PlayerGuards guards = new PlayerGuards(mock(FreezeCore.class), staffMode, visibility);

    @BeforeAll
    static void bootstrap() {
        GameBootstrap.run();
    }

    @Test
    void everyEntryButTheHiddenPlayerStaysAsItWasEvenOneOfAnotherModsFakePlayer() {
        visibility.hide(viewer.getUUID(), vanished.getUUID());
        ServerPlayer fake = TestPlayers.withId(UUID.randomUUID());
        ClientboundPlayerInfoUpdatePacket latency = latencyOf(visible, vanished, fake);
        List<Entry> sent = latency.entries();

        assertEquals(List.of(sent.get(0), sent.get(2)), ListedPlayers.entriesFor(guards, viewer, latency));
    }

    @Test
    void aViewerFromWhomNobodyIsHiddenGetsTheUpdateAsItIs() {
        visibility.hide(visible.getUUID(), vanished.getUUID());
        ClientboundPlayerInfoUpdatePacket latency = latencyOf(visible, vanished);

        assertSame(latency, ListedPlayers.infoFor(guards, viewer, latency));
    }

    @Test
    void anUpdateThatNamesOnlyTheHiddenPlayerIsNotSent() {
        when(staffMode.arrivesVanished(vanished.getUUID())).thenReturn(true);

        assertNull(ListedPlayers.infoFor(guards, viewer, latencyOf(vanished)));
    }

    @Test
    void onlyAnUpdateThatNamesAHiddenPlayerIsSplitPerViewer() {
        assertFalse(ListedPlayers.namesHidden(guards, latencyOf(visible, vanished)));

        visibility.hide(viewer.getUUID(), vanished.getUUID());

        assertTrue(ListedPlayers.namesHidden(guards, latencyOf(visible, vanished)));
        assertFalse(ListedPlayers.namesHidden(guards, latencyOf(visible)));
    }

    @Test
    void theListLeavesOutWhoIsHiddenFromTheViewer() {
        visibility.hide(viewer.getUUID(), vanished.getUUID());
        List<ServerPlayer> online = List.of(viewer, visible, vanished);

        assertEquals(List.of(viewer, visible), ListedPlayers.visibleTo(guards, viewer, online));
        assertEquals(online, ListedPlayers.visibleTo(guards, vanished, online));
    }

    private ClientboundPlayerInfoUpdatePacket latencyOf(ServerPlayer... listed) {
        List<Entry> entries = new ArrayList<>();
        for (ServerPlayer player : listed) {
            UUID uuid = player.getUUID();
            Entry entry = mock(Entry.class);
            when(entry.profileId()).thenReturn(uuid);
            entries.add(entry);
        }
        ClientboundPlayerInfoUpdatePacket packet = mock(ClientboundPlayerInfoUpdatePacket.class);
        when(packet.entries()).thenReturn(entries);
        return packet;
    }
}
