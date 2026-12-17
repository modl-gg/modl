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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SectionCodeVelocityActorTest {
    private final Map<UUID, Player> online = new HashMap<>();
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
                SectionCodeVelocityActor.originOf(mock(ConsoleCommandSource.class), online::get, () -> ConsoleDispatch.CONSOLE_INPUT));
        CommandOrigin other = SectionCodeVelocityActor.originOf(mock(ConsoleCommandSource.class), online::get, () -> ConsoleDispatch.OTHER);

        assertEquals(CommandOrigin.indirectConsole(), other);
        assertEquals(false, other.isLocalConsole());
    }

    @Test
    void aPlayerIsThatPlayer() {
        UUID id = UUID.randomUUID();
        Player player = player(id);
        online.put(id, player);

        SectionCodeVelocityActor actor = actorOf(player);

        assertEquals(CommandOrigin.player(id), actor.origin());
        assertEquals(id, actor.uniqueId());
    }

    @Test
    void aPlayerThatIsNotTheConnectedPlayerIsUnrecognized() {
        UUID id = UUID.randomUUID();
        online.put(id, player(id));

        assertEquals(CommandOrigin.unrecognized(), actorOf(player(id)).origin());
        assertEquals(CommandOrigin.unrecognized(), actorOf(player(UUID.randomUUID())).origin());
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

    private SectionCodeVelocityActor actorOf(CommandSource source) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, online::get, () -> ConsoleDispatch.OTHER), null);
    }

    private static Player player(UUID id) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        return player;
    }

    private Component sent() {
        ArgumentCaptor<ComponentLike> message = ArgumentCaptor.forClass(ComponentLike.class);
        verify(source).sendMessage(message.capture());
        return message.getValue().asComponent();
    }
}
