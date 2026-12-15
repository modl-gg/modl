package gg.modl.minecraft.core.command.brigadier;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class LampInputTreeTest {
    private final Command<Object> dispatch = context -> 1;
    private final Command<Object> typed = context -> 2;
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
    }

    @Test
    void aRootThatNeedsMoreInputRunsTheDispatchInsteadOfFailing() {
        assertSame(dispatch, commandFor("probe"));
        assertSame(dispatch, commandFor("probe find"));
        assertSame(dispatch, commandFor("probe find Target"));
    }

    @Test
    void anUnknownSubcommandRunsTheDispatch() {
        assertSame(dispatch, commandFor("probe nope"));
        assertSame(dispatch, commandFor("probe nope with more words"));
    }

    @Test
    void anArgumentTheTypedNodeCannotReadRunsTheDispatch() {
        assertSame(dispatch, commandFor("probe find #QPGGDOOF"));
        assertSame(dispatch, commandFor("probe find bad-name! extra"));
    }

    @Test
    void inputTheTypedNodesAcceptKeepsItsOwnCommand() {
        assertSame(typed, commandFor("probe find Target spamming in chat"));
    }

    @Test
    void aNodeThatAlreadyTakesTheRestOfTheInputGetsNoSecondOne() {
        CommandNode<Object> name = completed.getChild("find").getChild("name");
        CommandNode<Object> reason = name.getChild("reason");

        assertNotNull(name.getChild(LampInputTree.REMAINING_INPUT));
        assertNull(reason.getChild(LampInputTree.REMAINING_INPUT));
    }

    private Command<Object> commandFor(String input) {
        ParseResults<Object> results = dispatcher.parse(input, new Object());
        assertFalse(results.getReader().canRead(), input + " left unread input");
        return results.getContext().getCommand();
    }
}
