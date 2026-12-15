package gg.modl.backend.update.launcher;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.deployment.LauncherProtocol;
import org.junit.jupiter.api.Test;

class ChildExitTest {
    @Test
    void aRestartRequestIsNotAnUpdateRestart() {
        ChildExit restart = new ChildExit(LauncherProtocol.RESTART_EXIT_CODE, false);
        ChildExit update = new ChildExit(LauncherProtocol.RESTART_FOR_UPDATE_EXIT_CODE, false);

        assertThat(restart.restartRequested()).isTrue();
        assertThat(restart.restartForUpdate()).isFalse();
        assertThat(update.restartRequested()).isFalse();
        assertThat(update.restartForUpdate()).isTrue();
    }
}
