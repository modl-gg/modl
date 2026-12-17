package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SectionCodeVelocityActorTest {
    private final CommandSource source = mock(CommandSource.class);
    private final SectionCodeVelocityActor actor = actorOf(source);

    @Test
    void sectionCodedRepliesRenderAsColoursInsteadOfLiteralCodes() {
        actor.sendRawMessage("§aStaff mode enabled");

        assertEquals(Component.text("Staff mode enabled", NamedTextColor.GREEN), sent());
    }

    @Test
    void ampersandCodedRepliesRenderToo() {
        actor.sendRawMessage("&eClick to inspect");

        assertEquals(Component.text("Click to inspect", NamedTextColor.YELLOW), sent());
    }

    @Test
    void angleBracketsInUsageTextStayLiteral() {
        actor.sendRawMessage("&cUsage: /ban <player> [reason]");

        assertEquals(Component.text("Usage: /ban <player> [reason]", NamedTextColor.RED), sent());
    }

    @Test
    void theNetworkConsoleActorRendersSectionCodesToo() {
        CommandSource console = mock(ConsoleCommandSource.class);
        new VelocityNetworkConsoleActor(console, null, new NetworkConsoleRun()).sendRawMessage("\u00a7aSent to the proxy");

        ArgumentCaptor<ComponentLike> message = ArgumentCaptor.forClass(ComponentLike.class);
        verify(console).sendMessage(message.capture());
        assertEquals(Component.text("Sent to the proxy", NamedTextColor.GREEN), message.getValue().asComponent());
    }

    @Test
    void aConsoleSourceIsWhatItsConsoleDispatchSays() {
        assertEquals(CommandOrigin.serverConsole(),
                SectionCodeVelocityActor.originOf(mock(ConsoleCommandSource.class), () -> ConsoleDispatch.CONSOLE_INPUT));
        CommandOrigin other = SectionCodeVelocityActor.originOf(mock(ConsoleCommandSource.class), () -> ConsoleDispatch.OTHER);

        assertEquals(CommandOrigin.indirectConsole(), other);
        assertEquals(false, other.isLocalConsole());
    }

    @Test
    void aPlayerIsThatPlayer() {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);

        SectionCodeVelocityActor actor = actorOf(player);

        assertEquals(CommandOrigin.player(id), actor.origin());
        assertEquals(id, actor.uniqueId());
    }

    @Test
    void anyOtherSourceIsUnrecognized() {
        assertEquals(CommandOrigin.unrecognized(), actorOf(source).origin());
    }

    @Test
    void theNetworkConsoleActorIsTheNetworkConsole() {
        VelocityNetworkConsoleActor console = new VelocityNetworkConsoleActor(mock(ConsoleCommandSource.class), null,
                new NetworkConsoleRun());

        assertEquals(CommandOrigin.networkConsole(), CommandOrigin.of(console));
    }

    private static SectionCodeVelocityActor actorOf(CommandSource source) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, () -> ConsoleDispatch.OTHER), null);
    }

    private Component sent() {
        ArgumentCaptor<ComponentLike> message = ArgumentCaptor.forClass(ComponentLike.class);
        verify(source).sendMessage(message.capture());
        return message.getValue().asComponent();
    }
}
