package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PluginLogger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdvancementAnnouncementsTest {
    private static final Component ANNOUNCEMENT = Component.text("Staffer has made the advancement [Into Fire]");

    private final UUID hidden = UUID.randomUUID();
    private final UUID visible = UUID.randomUUID();
    private final Set<UUID> quiet = Collections.singleton(hidden);
    private final AdvancementAnnouncements announcements = AdvancementAnnouncements
            .forEvent(AdvancementDone.class, uuid -> !quiet.contains(uuid), mock(PluginLogger.class))
            .orElseThrow(AssertionError::new);

    @Test
    void theAnnouncementOfAQuietPlayerIsRemoved() throws Exception {
        AdvancementDone event = new AdvancementDone(player(hidden), ANNOUNCEMENT);

        announcements.silenceIfHidden(event);

        assertNull(event.message());
    }

    @Test
    void theAnnouncementOfAnyOtherPlayerIsKept() throws Exception {
        AdvancementDone event = new AdvancementDone(player(visible), ANNOUNCEMENT);

        announcements.silenceIfHidden(event);

        assertEquals(ANNOUNCEMENT, event.message());
    }

    @Test
    void aServerWithoutTheAnnouncementSetterIsNotHandled() {
        assertFalse(AdvancementAnnouncements.forEvent(WithoutMessage.class, uuid -> true, mock(PluginLogger.class))
                .isPresent());
    }

    private static Player player(UUID uuid) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        return player;
    }

    public static final class AdvancementDone extends PlayerEvent {
        private static final HandlerList HANDLERS = new HandlerList();

        private @Nullable Component message;

        AdvancementDone(Player who, Component message) {
            super(who);
            this.message = message;
        }

        public @Nullable Component message() {
            return message;
        }

        public void message(@Nullable Component message) {
            this.message = message;
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }

        public static HandlerList getHandlerList() {
            return HANDLERS;
        }
    }

    public static final class WithoutMessage extends PlayerEvent {
        private static final HandlerList HANDLERS = new HandlerList();

        WithoutMessage(Player who) {
            super(who);
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }

        public static HandlerList getHandlerList() {
            return HANDLERS;
        }
    }
}
