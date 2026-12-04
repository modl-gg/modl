package gg.modl.backend.update.launcher;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.update.EmbeddedUpdateContract;
import gg.modl.update.HostDescriptor;
import gg.modl.update.ReleaseVersion;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChildExitTest {
    @Test
    void aRestartRequestIsNotAnUpdateRestart() {
        SupervisedServer.ChildExit restart = new SupervisedServer.ChildExit(EmbeddedUpdateContract.RESTART_EXIT_CODE, false);
        SupervisedServer.ChildExit update = new SupervisedServer.ChildExit(EmbeddedUpdateContract.RESTART_FOR_UPDATE_EXIT_CODE, false);

        assertThat(restart.restartRequested()).isTrue();
        assertThat(restart.restartForUpdate()).isFalse();
        assertThat(update.restartRequested()).isFalse();
        assertThat(update.restartForUpdate()).isTrue();
    }

    @Test
    void aLauncherThatSpeaksTheLauncherApiRestartsItsChildWhateverItsVersion() {
        assertThat(UpdateLauncher.restartsChildren(null)).as("no launcher: the server supervises itself").isTrue();
        assertThat(UpdateLauncher.restartsChildren(launcher(EmbeddedUpdateContract.LAUNCHER_API, "3.0.0")))
            .as("an older base jar supervising an updated child").isTrue();
        assertThat(UpdateLauncher.restartsChildren(launcher(EmbeddedUpdateContract.LAUNCHER_API, "3.1.2"))).isTrue();
        assertThat(UpdateLauncher.restartsChildren(launcher(EmbeddedUpdateContract.LAUNCHER_API + 1, "3.0.0"))).isTrue();
        assertThat(UpdateLauncher.restartsChildren("0:3.0.0:")).as("an api below the launcher api").isFalse();
        assertThat(UpdateLauncher.restartsChildren("not a descriptor")).isFalse();
    }

    private static String launcher(int api, String version) {
        return new HostDescriptor(api, ReleaseVersion.parse(version), List.of()).toString();
    }
}
