package gg.modl.minecraft.core.command.brigadier;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class LampInputTreeTest {
    private static final int DISPATCHED = 1;
    private static final int TYPED = 2;

    private final List<String> dispatchedInputs = new ArrayList<>();
    private final Command<Object> dispatch = context -> {
        dispatchedInputs.add(context.getInput());
        return DISPATCHED;
    };
    private final Command<Object> typed = context -> {
        dispatchedInputs.add(context.getInput());
        return TYPED;
    };
    private final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
    private LiteralCommandNode<Object> completed;

    @BeforeEach
    void completeALampShapedTree() {
        LiteralCommandNode<Object> lampRoot = LiteralArgumentBuilder.literal("probe")
                .then(LiteralArgumentBuilder.literal("find")
                        .then(RequiredArgumentBuilder.argument("name", StringArgumentType.string())
                                .then(RequiredArgumentBuilder.argument("reason", StringArgumentType.greedyString())
                                        .executes(typed))))
                .build();
        completed = new LampInputTree<>(dispatch).complete(lampRoot);
        dispatcher.getRoot().addChild(completed);
        dispatcher.register(LiteralArgumentBuilder.literal("execute")
                .then(LiteralArgumentBuilder.literal("run").redirect(dispatcher.getRoot())));
    }

    @Test
    void aCommandReachedThroughARedirectSeesOnlyItsOwnInput() throws CommandSyntaxException {
        dispatcher.execute("execute run probe find Target spamming in chat", new Object());
        dispatcher.execute("execute run probe nope", new Object());
        dispatcher.execute("probe find Target spamming", new Object());

        assertEquals(Arrays.asList("probe find Target spamming in chat", "probe nope", "probe find Target spamming"),
                dispatchedInputs);
    }

    @Test
    void aRootThatNeedsMoreInputRunsTheDispatchInsteadOfFailing() {
        assertEquals(DISPATCHED, resultOf("probe"));
        assertEquals(DISPATCHED, resultOf("probe find"));
        assertEquals(DISPATCHED, resultOf("probe find Target"));
    }

    @Test
    void anUnknownSubcommandRunsTheDispatch() {
        assertEquals(DISPATCHED, resultOf("probe nope"));
        assertEquals(DISPATCHED, resultOf("probe nope with more words"));
    }

    @Test
    void anArgumentTheTypedNodeCannotReadRunsTheDispatch() {
        assertEquals(DISPATCHED, resultOf("probe find #QPGGDOOF"));
        assertEquals(DISPATCHED, resultOf("probe find bad-name! extra"));
    }

    @Test
    void inputTheTypedNodesAcceptKeepsItsOwnCommand() {
        assertEquals(TYPED, resultOf("probe find Target spamming in chat"));
    }

    @Test
    void aNodeThatAlreadyTakesTheRestOfTheInputGetsNoSecondOne() {
        CommandNode<Object> name = completed.getChild("find").getChild("name");
        CommandNode<Object> reason = name.getChild("reason");

        assertNotNull(name.getChild(LampInputTree.REMAINING_INPUT));
        assertNull(reason.getChild(LampInputTree.REMAINING_INPUT));
    }

    private int resultOf(String input) {
        ParseResults<Object> results = dispatcher.parse(input, new Object());
        assertFalse(results.getReader().canRead(), input + " left unread input");
        try {
            return dispatcher.execute(results);
        } catch (CommandSyntaxException failed) {
            throw new AssertionError(input + " did not run", failed);
        }
    }
}
