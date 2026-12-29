package gg.modl.backend.ai.capability;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.List;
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
                       List<UseWatch<D>> watches) {
        return unitOfWork.write(() -> {
            SettingsWrite<D> write = changed(document, change, watches);
            audit.apply(write.before(), write.after().data())
                .ifPresent(description -> auditor.recordStaffAction(instance.instance(), actorEmail, description));
            return write.after().data();
        });
    }

    public <D> D write(Document<D> document, String actorEmail, UnaryOperator<D> change, BiFunction<D, D, Optional<String>> audit,
                       Function<D, Optional<String>> effectiveUse, Runnable useChanged) {
        return write(document, actorEmail, change, audit, List.of(new UseWatch<>(effectiveUse, useChanged)));
    }

    public <D> D writeUnaudited(Document<D> document, UnaryOperator<D> change, List<UseWatch<D>> watches) {
        return unitOfWork.write(() -> changed(document, change, watches).after().data());
    }

    private <D> SettingsWrite<D> changed(Document<D> document, UnaryOperator<D> change, List<UseWatch<D>> watches) {
        SettingsWrite<D> write = document.change(change);
        for (UseWatch<D> watch : watches) {
            if (!watch.use().apply(write.before()).equals(watch.use().apply(write.after().data()))) {
                unitOfWork.afterCommit(watch.changed());
            }
        }
        return write;
    }

    public record UseWatch<D>(Function<D, Optional<String>> use, Runnable changed) {
    }

    @FunctionalInterface
    public interface Document<D> {
        SettingsWrite<D> change(UnaryOperator<D> change);
    }
}
