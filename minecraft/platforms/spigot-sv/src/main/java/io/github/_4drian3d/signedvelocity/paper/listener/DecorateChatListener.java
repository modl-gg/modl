package io.github._4drian3d.signedvelocity.paper.listener;

import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import io.papermc.paper.event.player.AsyncChatDecorateEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;

import static net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText;

@SuppressWarnings("UnstableApiUsage")
public final class DecorateChatListener implements EventListener<AsyncChatDecorateEvent>, LocalExecutionDetector {
    private final SignedQueue chatQueue;

    public DecorateChatListener(final SignedQueue chatQueue) {
        this.chatQueue = chatQueue;
    }

    @Override
    public EventPriority priority() {
        return EventPriority.LOWEST;
    }

    @Override
    public boolean ignoreCancelled() {
        return true;
    }

    @Override
    public void handle(AsyncChatDecorateEvent event) {
        final Player player = event.player();

        if (player == null) return;
        if (CHECK_FOR_LOCAL_CHAT && (!event.isAsynchronous() || isLocal())) return;

        this.chatQueue.dataFrom(player.getUniqueId())
                .acceptNextResultWithoutAdvance(SignedConstants.verdictKey(plainText().serialize(event.originalMessage())), result -> {
                    final String modifiedChat = result.toModify();
                    if (modifiedChat != null) {
                        event.result(Component.text(modifiedChat));
                    }
                });
    }

    @Override
    public Class<AsyncChatDecorateEvent> eventClass() {
        return AsyncChatDecorateEvent.class;
    }

    @Override
    public boolean isLocal() {
        return WALKER.walk(stream -> stream.limit(20)
                .map(StackWalker.StackFrame::getMethodName)
                .noneMatch(LocalExecutionDetector::isPlayerChatFrame));
    }
}
