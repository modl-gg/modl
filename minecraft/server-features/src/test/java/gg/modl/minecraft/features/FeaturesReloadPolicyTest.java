package gg.modl.minecraft.features;

import gg.modl.minecraft.core.command.CommandOrigin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FeaturesReloadPolicyTest {
    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyOrigin")
    void onlyPlayersTheConsoleAndRconMayReloadWithTheRight(CommandOrigin origin, boolean admitted) {
        assertEquals(admitted, FeaturesReloadPolicy.admits(origin, () -> true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyOrigin")
    void noOriginMayReloadWithoutTheRight(CommandOrigin origin, boolean admitted) {
        assertFalse(FeaturesReloadPolicy.admits(origin, () -> false));
    }

    @Test
    void everyOriginKindIsCovered() {
        Set<CommandOrigin.Kind> covered = EnumSet.noneOf(CommandOrigin.Kind.class);
        for (Arguments arguments : everyOrigin()) covered.add(((CommandOrigin) arguments.get()[0]).kind());

        assertEquals(EnumSet.allOf(CommandOrigin.Kind.class), covered);
    }

    static List<Arguments> everyOrigin() {
        return Arrays.asList(
                Arguments.of(CommandOrigin.player(PLAYER), true),
                Arguments.of(CommandOrigin.serverConsole(), true),
                Arguments.of(CommandOrigin.remoteConsole(), true),
                Arguments.of(CommandOrigin.networkConsole(), false),
                Arguments.of(CommandOrigin.indirectConsole(), false),
                Arguments.of(CommandOrigin.function(), false),
                Arguments.of(CommandOrigin.commandBlock(), false),
                Arguments.of(CommandOrigin.executedAs(CommandOrigin.serverConsole(), TARGET), false),
                Arguments.of(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), false),
                Arguments.of(CommandOrigin.executedAs(CommandOrigin.player(PLAYER), TARGET), false),
                Arguments.of(CommandOrigin.unrecognized(), false));
    }
}
