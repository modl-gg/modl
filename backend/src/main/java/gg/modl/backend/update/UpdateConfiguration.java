package gg.modl.backend.update;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.infrastructure.startup.AttemptProgress;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.guard.RecordedAttemptProgress;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.UpdateFiles;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class UpdateConfiguration {
    @Bean
    UpdateFiles updateFiles(DataDirectoryProperties dataDirectory) {
        return new UpdateFiles(dataDirectory.root());
    }

    @Bean
    ReleaseTrust releaseTrust(UpdateFiles files) {
        return ReleaseTrust.of(ReleaseKeys.bundled(), files);
    }

    @Bean
    ReleaseBuild releaseBuild() {
        return ReleaseBuild.current();
    }

    @Bean
    AttemptProgress attemptProgress(DeploymentProfile profile, UpdateFiles files, Clock clock) {
        return new RecordedAttemptProgress(files, profile.hostProgress(), clock);
    }
}
