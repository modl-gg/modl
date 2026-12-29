package gg.modl.backend.update.check;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.update.release.SignedRelease;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UpdateNotices {
    private final OperatorNotice notice;
    private final UpdatePlanner planner;

    public void releaseAvailable(SignedRelease release) {
        notice.publish("modl {} is available (this server runs {}). {}", release.version(), planner.running(),
            planner.howToUpdate(release));
    }
}
