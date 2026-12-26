package gg.modl.minecraft.core.command;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.StaffActionFixture;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.util.ApiFailures;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerTargetsTest {
    private final StaffActionFixture fixture = new StaffActionFixture();
    private final AbstractPlayer viewer = fixture.player("Viewer");
    private final AbstractPlayer target = fixture.player("Target");
    private final FakeCommandActor actor = new FakeCommandActor(viewer.getUuid(), "Viewer");
    private final PlayerTargets targets = new PlayerTargets(
            new PlayerLookupService(fixture.platform, TestHttpClients.connected(new FakeModlHttpClient()), Runnable::run, false),
            fixture.platform, fixture.locale, fixture.moderation);
    private final List<AbstractPlayer> reached = new ArrayList<>();

    @Test
    void aVisibleOnlinePlayerIsReached() {
        targets.withVisibleOnlinePlayer(actor, PlayerName.parse("Target"), reached::add);

        assertEquals(Collections.singletonList(target), reached);
        assertEquals(Collections.emptyList(), actor.messages());
    }

    @Test
    void aHiddenPlayerAnswersLikeAnOfflineOne() {
        fixture.moderation.setVanished(target.getUuid(), true);

        targets.withVisibleOnlinePlayer(actor, PlayerName.parse("Target"), reached::add);

        assertNotOnline();
    }

    @Test
    void aPlayerWhoIsNotOnlineIsNotReached() {
        fixture.platform.register(new AbstractPlayer(UUID.randomUUID(), "Leaving", false));

        targets.withVisibleOnlinePlayer(actor, PlayerName.parse("Leaving"), reached::add);

        assertNotOnline();
    }

    @Test
    void staffCommandsReachAHiddenPlayer() {
        fixture.moderation.setVanished(target.getUuid(), true);

        targets.withOnlinePlayer(actor, PlayerName.parse("Target"), reached::add);

        assertEquals(Collections.singletonList(target), reached);
    }

    private void assertNotOnline() {
        assertEquals(Collections.emptyList(), reached);
        assertEquals(Collections.singletonList(ApiFailures.PLAYER_NOT_ONLINE_KEY), actor.messages());
    }
}
