package gg.modl.minecraft.core.command;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CommandOriginPolicyTest {
    private static final CommandSourceSettings NONE = CommandSourceSettings.NONE;
    private static final CommandSourceSettings BLOCKS = new CommandSourceSettings(true, false);
    private static final CommandSourceSettings EXECUTE_AS = new CommandSourceSettings(false, true);
    private static final CommandSourceSettings BOTH = new CommandSourceSettings(true, true);
    private static final List<CommandSourceSettings> EVERY_SETTING = Arrays.asList(NONE, BLOCKS, EXECUTE_AS, BOTH);

    private final UUID player = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @Test
    void playersAndConsolesAreAlwaysAdmitted() {
        for (CommandSourceSettings settings : EVERY_SETTING) {
            assertNull(refusal(settings, CommandOrigin.player(player)), settings.toString());
            assertNull(refusal(settings, CommandOrigin.serverConsole()), settings.toString());
            assertNull(refusal(settings, CommandOrigin.remoteConsole()), settings.toString());
            assertNull(refusal(settings, CommandOrigin.networkConsole()), settings.toString());
            assertNull(refusal(settings, CommandOrigin.indirectConsole()), settings.toString());
            assertNull(refusal(settings, CommandOrigin.function()), settings.toString());
        }
    }

    @Test
    void anUnrecognizedOriginIsAlwaysRefused() {
        for (CommandSourceSettings settings : EVERY_SETTING) {
            assertEquals(CommandOriginPolicy.UNRECOGNIZED, refusal(settings, CommandOrigin.unrecognized()), settings.toString());
        }
    }

    @Test
    void commandBlocksNeedTheirSwitch() {
        CommandOrigin block = CommandOrigin.commandBlock();

        assertEquals(CommandOriginPolicy.COMMAND_BLOCKS_OFF, refusal(NONE, block));
        assertNull(refusal(BLOCKS, block));
        assertEquals(CommandOriginPolicy.COMMAND_BLOCKS_OFF, refusal(EXECUTE_AS, block));
        assertNull(refusal(BOTH, block));
    }

    @Test
    void executeAsAPlayerFromADirectIssuerNeedsItsSwitch() {
        for (CommandOrigin issuer : Arrays.asList(CommandOrigin.player(player), CommandOrigin.serverConsole(),
                CommandOrigin.remoteConsole(), CommandOrigin.networkConsole())) {
            CommandOrigin origin = CommandOrigin.executedAs(issuer, target);

            assertEquals(CommandOriginPolicy.EXECUTE_AS_OFF, refusal(NONE, origin), issuer.toString());
            assertEquals(CommandOriginPolicy.EXECUTE_AS_OFF, refusal(BLOCKS, origin), issuer.toString());
            assertNull(refusal(EXECUTE_AS, origin), issuer.toString());
            assertNull(refusal(BOTH, origin), issuer.toString());
        }
    }

    @Test
    void executeAsFromACommandBlockNeedsBothSwitches() {
        CommandOrigin origin = CommandOrigin.executedAs(CommandOrigin.commandBlock(), target);

        assertEquals(CommandOriginPolicy.COMMAND_BLOCKS_OFF, refusal(NONE, origin));
        assertEquals(CommandOriginPolicy.EXECUTE_AS_OFF, refusal(BLOCKS, origin));
        assertEquals(CommandOriginPolicy.COMMAND_BLOCKS_OFF, refusal(EXECUTE_AS, origin));
        assertNull(refusal(BOTH, origin));
    }

    @Test
    void executeAsAnythingButAPlayerIsRefusedEvenWithTheSwitch() {
        CommandOrigin origin = CommandOrigin.executedAs(CommandOrigin.serverConsole(), null);

        assertEquals(CommandOriginPolicy.EXECUTE_AS_OFF, refusal(NONE, origin));
        assertEquals(CommandOriginPolicy.EXECUTE_AS_NOT_PLAYER, refusal(EXECUTE_AS, origin));
        assertEquals(CommandOriginPolicy.EXECUTE_AS_NOT_PLAYER, refusal(BOTH, origin));
    }

    @Test
    void executeAsFromAnUnrecognizedIssuerIsRefusedAsUnrecognized() {
        assertEquals(CommandOriginPolicy.UNRECOGNIZED,
                refusal(BOTH, CommandOrigin.executedAs(CommandOrigin.unrecognized(), target)));
    }

    @Test
    void appliedSettingsTakeEffectAtOnce() {
        CommandOriginPolicy policy = new CommandOriginPolicy(NONE);
        assertEquals(CommandOriginPolicy.COMMAND_BLOCKS_OFF, policy.refusal(CommandOrigin.commandBlock()));

        policy.apply(BLOCKS);

        assertNull(policy.refusal(CommandOrigin.commandBlock()));
        assertEquals(BLOCKS, policy.settings());
    }

    private static String refusal(CommandSourceSettings settings, CommandOrigin origin) {
        return new CommandOriginPolicy(settings).refusal(origin);
    }
}
