package gg.modl.backend.hostedimport.job;

import gg.modl.backend.hostedimport.model.ImportChoices;
import gg.modl.backend.hostedimport.model.ImportPhase;

public interface PhaseStep {
    ImportPhase phase();

    long total(ImportPlan plan, ImportChoices choices);

    void run(PhaseRun run);
}
