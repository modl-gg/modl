package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandNodeTypesTest {
    @Test
    void stringsKeepHowMuchInputTheyTake() {
        assertEquals(StringArgument.word(), CommandNodeTypes.argument(StringArgumentType.word()));
        assertEquals(StringArgument.string(), CommandNodeTypes.argument(StringArgumentType.string()));
        assertEquals(StringArgument.greedyString(), CommandNodeTypes.argument(StringArgumentType.greedyString()));
        assertEquals(StringArgument.greedyString(), CommandNodeTypes.greedyString());
        assertNotEquals(StringArgument.word(), CommandNodeTypes.argument(StringArgumentType.greedyString()));
    }

    @Test
    void numbersKeepTheirBounds() {
        assertEquals(IntegerArgument.integer(1, 64), CommandNodeTypes.argument(IntegerArgumentType.integer(1, 64)));
        assertNotEquals(IntegerArgument.integer(1, 64), CommandNodeTypes.argument(IntegerArgumentType.integer(1, 65)));
        assertEquals(LongArgument.longArg(-5L, 5L), CommandNodeTypes.argument(LongArgumentType.longArg(-5L, 5L)));
        assertEquals(DoubleArgument.doubleArg(0.5, 2.5), CommandNodeTypes.argument(DoubleArgumentType.doubleArg(0.5, 2.5)));
        assertEquals(FloatArgument.floatArg(0.5F, 2.5F), CommandNodeTypes.argument(FloatArgumentType.floatArg(0.5F, 2.5F)));
    }

    @Test
    void booleansBecomeTheVanillaBoolean() {
        assertEquals(BooleanArgument.bool(), CommandNodeTypes.argument(BoolArgumentType.bool()));
    }

    @Test
    void aTypeWithoutAVanillaCounterpartIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> CommandNodeTypes.argument(new UnknownArgument()));
    }

    @Test
    void aNodeWithoutSuggestionsKeepsNone() {
        assertNull(CommandNodeTypes.suggestions(null));
    }

    private static final class UnknownArgument implements ArgumentType<String> {
        @Override
        public String parse(StringReader reader) {
            return reader.getRemaining();
        }
    }
}
