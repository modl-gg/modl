package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.backend.update.install.InstanceRestart.Mode;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;

class InstanceRestartTest {
    @Test
    void theBuiltInPanelRestartsThroughThePlugin() {
        AtomicInteger requested = new AtomicInteger();

        InstanceRestart restart = restartFor(TestProfiles.embedded("3.0.0", Set.of(), requested::incrementAndGet));
        restart.restart();

        assertThat(restart.mode()).isEqualTo(Mode.IN_PLACE);
        assertThat(requested).hasValue(1);
    }

    @Test
    void theImageExitsForItsRestartPolicyAndASupervisedJarRestartsInPlace() {
        assertThat(restartFor(new DeploymentProfile.Docker()).mode()).isEqualTo(Mode.EXIT);
        assertThat(restartFor(TestProfiles.jar("3.0.0", Set.of())).mode()).isEqualTo(Mode.IN_PLACE);
    }

    @Test
    void unmanagedStartsAndHostsWithoutRestartAreRestartedByTheOperator() {
        DeploymentProfile oldLauncher = new DeploymentProfile.SupervisedJar(LauncherProtocol.parse("version=3.0.0"));
        DeploymentProfile oldPlugin = TestProfiles.embeddedWithoutPanelRestart("3.0.0");
        for (DeploymentProfile profile : List.of(new DeploymentProfile.Unmanaged(), oldLauncher, oldPlugin)) {
            InstanceRestart restart = restartFor(profile);

            assertThat(restart.mode()).as(profile.label()).isEqualTo(Mode.MANUAL);
            assertThatThrownBy(restart::restart).isInstanceOf(IllegalStateException.class);
        }
    }

    private static InstanceRestart restartFor(DeploymentProfile profile) {
        return new UpdateHostConfiguration().instanceRestart(profile, mock(ConfigurableApplicationContext.class));
    }
}
