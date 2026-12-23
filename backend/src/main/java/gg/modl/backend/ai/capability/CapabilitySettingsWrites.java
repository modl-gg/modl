package gg.modl.backend.ai.capability;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class CapabilitySettingsWrites {
    private final UnitOfWork unitOfWork;
    private final PanelActionAuditor auditor;
    private final InstanceContext instance;

    public CapabilitySettingsWrites(UnitOfWork unitOfWork, PanelActionAuditor auditor, InstanceContext instance) {
        this.unitOfWork = unitOfWork;
        this.auditor = auditor;
        this.instance = instance;
    }

    public <D> D write(Document<D> document, String actorEmail, UnaryOperator<D> change, BiFunction<D, D, Optional<String>> audit,
                       Function<D, Optional<String>> effectiveFingerprint, Runnable connectionChanged) {
        return unitOfWork.write(() -> {
            SettingsWrite<D> write = document.change(change);
            D after = write.after().data();
            audit.apply(write.before(), after)
                .ifPresent(description -> auditor.recordStaffAction(instance.instance(), actorEmail, description));
            if (!effectiveFingerprint.apply(write.before()).equals(effectiveFingerprint.apply(after))) {
                unitOfWork.afterCommit(connectionChanged);
            }
            return after;
        });
    }

    @FunctionalInterface
    public interface Document<D> {
        SettingsWrite<D> change(UnaryOperator<D> change);
    }
}
