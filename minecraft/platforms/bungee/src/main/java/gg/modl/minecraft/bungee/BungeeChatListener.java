package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.chat.ChatCommandLogService;
import gg.modl.minecraft.core.chat.ChatSender;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.command.AsyncCommandExecutor;
import gg.modl.minecraft.core.command.ConnectedPlayers;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import lombok.RequiredArgsConstructor;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

@RequiredArgsConstructor
public final class BungeeChatListener implements Listener {
    private static final String COMMAND_PREFIX = "/";
    private static final String MODL_NAMESPACE = "modl:";

    private final ChatService chatService;
    private final CommandInterceptService commandInterceptService;
    private final ChatCommandLogService chatCommandLogService;
    private final AsyncCommandExecutor asyncExecutor;
    private final LocaleManager localeManager;
    private final ProxyServer proxy;
    private final BungeeChat chat;
    private final ConnectedPlayers<ProxiedPlayer> players;

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(ChatEvent event) {
        if (!(event.getSender() instanceof ProxiedPlayer)) return;
        ProxiedPlayer player = (ProxiedPlayer) event.getSender();
        if (event.isCommand()) {
            gateCommand(event, player);
        } else {
            gateChat(event, player);
        }
    }

    @EventHandler(priority = Byte.MAX_VALUE)
    public void onChatDelivered(ChatEvent event) {
        if (!(event.getSender() instanceof ProxiedPlayer)) return;
        ProxiedPlayer player = (ProxiedPlayer) event.getSender();
        if (event.isCommand()) {
            chatCommandLogService.addCommand(player.getUniqueId().toString(), player.getName(), event.getMessage(),
                    serverNameOf(player));
            if (!event.isCancelled()) runModlCommand(event, player);
        } else {
            ChatSender.connected(players, player, player.getUniqueId(), player.getName())
                    .ifPresent(sender -> chatService.recordChat(sender, event.getMessage(), serverNameOf(player), event.isCancelled()));
        }
    }

    private void gateChat(ChatEvent event, ProxiedPlayer player) {
        ChatSender.connected(players, player, player.getUniqueId(), player.getName()).ifPresent(sender -> {
            ChatService.Result result = chatService.handleChat(sender, event.getMessage(), event.isCancelled(),
                    message -> reply(player, message));
            if (result == ChatService.Result.CANCELLED) event.setCancelled(true);
        });
    }

    private void gateCommand(ChatEvent event, ProxiedPlayer player) {
        if (event.isCancelled()) return;
        CommandInterceptService.CommandResult result = commandInterceptService.check(player.getUniqueId(), event.getMessage());
        if (result.hasNotice()) reply(player, commandInterceptService.getNotice(result, player.getUniqueId()));
        if (result.blocks()) event.setCancelled(true);
    }

    private void runModlCommand(ChatEvent event, ProxiedPlayer player) {
        String commandLine = event.getMessage().substring(COMMAND_PREFIX.length()).trim();
        if (!isAsyncModlCommand(commandLine)) return;
        event.setCancelled(true);
        asyncExecutor.execute(() -> proxy.getPluginManager().dispatchCommand(player, commandLine),
                () -> reply(player, localeManager.text("menus.common.action_failed")));
    }

    private boolean isAsyncModlCommand(String commandLine) {
        if (commandLine.isEmpty()) return false;
        String label = commandLine.split("\\s")[0];
        return asyncExecutor.isAsyncCommand(label) || asyncExecutor.isAsyncCommand(label.replace(MODL_NAMESPACE, ""));
    }

    private void reply(ProxiedPlayer player, ChatText message) {
        player.sendMessage(chat.component(message));
    }

    private static String serverNameOf(ProxiedPlayer player) {
        return player.getServer() != null ? player.getServer().getInfo().getName() : "unknown";
    }
}
