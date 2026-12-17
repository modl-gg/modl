package gg.modl.minecraft.modded.adapter.mixin;

import net.minecraft.network.chat.ChatDecorator;
import net.minecraft.util.FutureChain;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.firstCall;

class ChatMixinTargetsTest {
    private static final String DECORATOR = TargetBytecode.internalName(ChatDecorator.class);
    private static final String CHAIN = TargetBytecode.internalName(FutureChain.class);

    @Test
    void exactlyOneNamedChatTaskFiltersTheMessageAndItDecidesAfterUnpackingAndBeforeDecoratingOrQueueing() throws IOException {
        ChatTask task = ChatTask.filtering();
        List<String> calls = task.calls();
        int decided = calls.indexOf(ChatTask.filterCall());

        assertTrue(ChatTask.selectedNames().contains(task.name()), task.name());
        assertTrue(firstCall(calls, ChatTask.LISTENER + ";getSignedMessage(") < decided, calls.toString());
        assertTrue(decided < firstCall(calls, DECORATOR + ";decorate("), calls.toString());
        assertTrue(decided < firstCall(calls, CHAIN + ";append("), calls.toString());
    }

    @Test
    void deliveryFollowsTheBroadcastOfAPlayerChatMessage() throws IOException {
        String broadcast = ChatTask.delivery().method()[0];

        assertTrue(TargetBytecode.callsByMethod(ChatTask.LISTENER).containsKey(broadcast), broadcast);
    }
}
