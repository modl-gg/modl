package gg.modl.backend.hostedimport.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.model.ImportBlocker;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.maintenance.MaintenanceConflict;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.proto.modl.v1.HostedImportBlocker;
import gg.modl.proto.modl.v1.HostedImportReason;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HostedImportReasonContractTest {
    @Test
    void everyReasonHasExactlyOneWireReason() {
        assertThat(Arrays.stream(ImportReason.values()).map(HostedImportProtoMapper::toProto))
            .doesNotHaveDuplicates()
            .containsExactlyInAnyOrderElementsOf(Arrays.stream(HostedImportReason.values())
                .filter(reason -> reason != HostedImportReason.HOSTED_IMPORT_REASON_UNSPECIFIED
                    && reason != HostedImportReason.UNRECOGNIZED)
                .toList());
    }

    @Test
    void everyBlockerHasExactlyOneWireBlockerOfTheSameName() {
        assertThat(Arrays.stream(ImportBlocker.values()))
            .allSatisfy(blocker -> assertThat(HostedImportProtoMapper.toBlocker(blocker).name())
                .isEqualTo("HOSTED_IMPORT_BLOCKER_" + blocker.name()));
        assertThat(Arrays.stream(ImportBlocker.values()).map(HostedImportProtoMapper::toBlocker))
            .doesNotHaveDuplicates()
            .containsExactlyInAnyOrderElementsOf(Arrays.stream(HostedImportBlocker.values())
                .filter(blocker -> blocker != HostedImportBlocker.HOSTED_IMPORT_BLOCKER_UNSPECIFIED
                    && blocker != HostedImportBlocker.UNRECOGNIZED)
                .toList());
    }

    @Test
    void everyMaintenanceConflictOfAHostedImportKeepsItsCodeAsTheBlockerName() {
        assertThat(hostedImportConflicts())
            .isNotEmpty()
            .allSatisfy(conflict -> assertThat(ImportBlocker.of(conflict).name()).isEqualTo(conflict.code()));
    }

    private static List<MaintenanceConflict> hostedImportConflicts() {
        return Arrays.stream(MaintenanceKind.values())
            .map(running -> MaintenanceConflicts.between(MaintenanceKind.HOSTED_IMPORT, running))
            .flatMap(Optional::stream)
            .toList();
    }
}
