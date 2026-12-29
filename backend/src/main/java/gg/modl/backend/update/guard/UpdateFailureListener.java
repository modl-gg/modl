package gg.modl.backend.update.guard;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.FailureDescriptions;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.deployment.DeploymentDetector;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.state.UpdateDirection;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationFailedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

public final class UpdateFailureListener implements ApplicationListener<ApplicationFailedEvent> {
    private static final Logger NOTICE = LoggerFactory.getLogger(OperatorNotice.LOGGER_NAME);
    private static final Logger LOG = LoggerFactory.getLogger(UpdateFailureListener.class);

    @Override
    public void onApplicationEvent(ApplicationFailedEvent event) {
        ConfigurableApplicationContext context = event.getApplicationContext();
        if (context == null) {
            return;
        }
        Environment environment = context.getEnvironment();
        UpdateFiles files = new UpdateFiles(new DataDirectoryProperties(environment.getProperty("modl.data-dir")).root());
        try {
            UpdateTransaction pending = files.readPending();
            if (pending == null || pending.direction() != UpdateDirection.FORWARD
                || !pending.to().equals(ReleaseBuild.current().version())) {
                return;
            }
            String reason = FailureDescriptions.describe(event.getException());
            UpdateTransaction failed = files.updatePending(pending.id(), current -> current.failed(reason));
            NOTICE.info("modl {} did not start: {}. {}", pending.to(), reason,
                UpdateWayBack.describe(failed != null ? failed : pending, profile(context, environment),
                    files.pendingFile()));
        } catch (IOException | RuntimeException e) {
            LOG.error("Could not record the failed update start", e);
        }
    }

    private static DeploymentProfile profile(ConfigurableApplicationContext context, Environment environment) {
        try {
            DeploymentProfile resolved = context.getBeanProvider(DeploymentProfile.class).getIfAvailable();
            if (resolved != null) {
                return resolved;
            }
            return DeploymentDetector.resolve(environment.getProperty(DeploymentDetector.PROPERTY),
                context.getBeanProvider(EmbeddedHostContract.Inputs.class).getIfAvailable());
        } catch (RuntimeException e) {
            return new DeploymentProfile.Unmanaged();
        }
    }
}
