package gg.modl.backend.update.compat;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.update.plugin.PluginUpdateTarget;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class PluginTargets {
    private final ApplicationEventPublisher events;
    private volatile PluginUpdateTarget current;

    public PluginTargets(ReleaseBuild build, ApplicationEventPublisher events) {
        this.events = events;
        this.current = new PluginUpdateTarget(build.version(), true, 0);
    }

    public PluginUpdateTarget current() {
        return current;
    }

    public void publish(PluginUpdateTarget target) {
        if (target.equals(current)) {
            return;
        }
        current = target;
        events.publishEvent(new PluginTargetChanged());
    }
}
