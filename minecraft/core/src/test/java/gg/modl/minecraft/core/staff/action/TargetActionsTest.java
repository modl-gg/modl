package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetActionsTest {
    private final StaffActionFixture fixture = new StaffActionFixture();
    private final AtomicBoolean vanishOnEnable = new AtomicBoolean(true);
    private final StaffModeActions staffMode = new StaffModeActions(fixture.context, vanishOnEnable::get);
    private final TargetActions actions = new TargetActions(fixture.context, staffMode);
    private final AbstractPlayer staff = fixture.moderator("Mod");
    private final AbstractPlayer target = fixture.player("Target");

    @Test
    void selectingATargetEntersStaffModeWithTheConfiguredVanishAndStoresTheTarget() {
        actions.select(fixture.actor(staff), target);

        assertTrue(fixture.moderation.isInStaffMode(staff.getUuid()));
        assertTrue(fixture.moderation.isVanished(staff.getUuid()));
        assertEquals(target.getUuid(), fixture.moderation.targetOf(staff.getUuid()));
        assertEquals("target.targeting", fixture.lastMessageTo(staff));
        assertEquals("staff_mode.enabled_broadcast", fixture.platform.staffBroadcasts().get(0));
    }

    @Test
    void staffModeWithoutVanishWhenTheSettingIsOff() {
        vanishOnEnable.set(false);

        actions.select(fixture.actor(staff), target);

        assertFalse(fixture.moderation.isVanished(staff.getUuid()));
    }

    @Test
    void aStaffMemberCannotTargetThemselves() {
        actions.select(fixture.actor(staff), staff);

        assertFalse(fixture.moderation.isInStaffMode(staff.getUuid()));
        assertEquals("target.cannot_target_self", fixture.lastMessageTo(staff));
    }

    @Test
    void aTargetOnAnotherServerConnectsTheStaffMemberThere() {
        fixture.platform.withBackend("survival").onServer(target.getUuid(), "survival");

        actions.select(fixture.actor(staff), target);

        assertEquals(target.getUuid(), fixture.moderation.targetOf(staff.getUuid()));
        assertEquals(singletonList(staff.getUuid() + "->survival"), fixture.platform.connections());
        assertTrue(fixture.platform.sentMessages().stream().anyMatch(m -> m.message().equals("target.connecting")));
    }

    @Test
    void anOfflineTargetIsRefusedWithoutStaffModeOrAConnect() {
        AbstractPlayer offline = new AbstractPlayer(UUID.randomUUID(), "Gone", false);

        actions.select(fixture.actor(staff), offline);

        assertFalse(fixture.moderation.isInStaffMode(staff.getUuid()));
        assertNull(fixture.moderation.targetOf(staff.getUuid()));
        assertTrue(fixture.platform.connections().isEmpty());
        assertEquals(singletonList("target.not_online"), messagesTo(staff));
    }

    @Test
    void aTargetWithoutAConnectableServerIsTargetedWithoutAConnectingMessage() {
        fixture.platform.onServer(target.getUuid(), "proxy");

        actions.select(fixture.actor(staff), target);

        assertEquals(target.getUuid(), fixture.moderation.targetOf(staff.getUuid()));
        assertTrue(fixture.platform.connections().isEmpty());
        assertFalse(messagesTo(staff).contains("target.connecting"));
    }

    private List<String> messagesTo(AbstractPlayer player) {
        return fixture.platform.sentMessages().stream()
                .filter(m -> m.uuid().equals(player.getUuid()))
                .map(FakePlatform.Message::message)
                .collect(Collectors.toList());
    }

    @Test
    void clearingReportsWhetherThereWasATarget() {
        assertFalse(actions.clear(fixture.actor(staff)));

        actions.select(fixture.actor(staff), target);

        assertTrue(actions.clear(fixture.actor(staff)));
        assertNull(fixture.moderation.targetOf(staff.getUuid()));
        assertTrue(fixture.moderation.isInStaffMode(staff.getUuid()));
        assertEquals("target.cleared", fixture.lastMessageTo(staff));
    }
}
