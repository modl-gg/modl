package gg.modl.minecraft.velocity;

import com.velocitypowered.api.proxy.config.ProxyConfig;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RateLimitedCommandsTest {
    private final ProxyConfig config = mock(ProxyConfig.class);
    private final PluginLogger logger = mock(PluginLogger.class);

    @Test
    void theConsoleNamesTheSettingWhenVelocityForwardsFastCommandsPastModl() {
        when(config.getCommandRatelimit()).thenReturn(50);
        when(config.isForwardCommandsIfRateLimited()).thenReturn(true);

        RateLimitedCommands.warnIfUnseen(config, logger);

        verify(logger).warning(contains("Set forward-commands-if-rate-limited = false in velocity.toml"));
    }

    @Test
    void nothingIsSaidWhenFastCommandsAreDroppedOrNotLimited() {
        when(config.getCommandRatelimit()).thenReturn(50, 0);
        when(config.isForwardCommandsIfRateLimited()).thenReturn(false, true);

        RateLimitedCommands.warnIfUnseen(config, logger);
        RateLimitedCommands.warnIfUnseen(config, logger);

        verifyNoInteractions(logger);
    }

    @Test
    void anOlderVelocityWithoutTheSettingStartsQuietly() {
        when(config.getCommandRatelimit()).thenThrow(new NoSuchMethodError());

        RateLimitedCommands.warnIfUnseen(config, logger);

        verifyNoInteractions(logger);
    }
}
