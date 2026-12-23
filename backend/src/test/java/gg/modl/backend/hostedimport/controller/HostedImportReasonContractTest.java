package gg.modl.backend.hostedimport.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.job.ImportEligibility;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.maintenance.MaintenanceConflict;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.proto.modl.v1.HostedImportBlocker;
import gg.modl.proto.modl.v1.HostedImportReason;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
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
    void everyBlockerTheStateCanNameHasExactlyOneWireBlocker() {
        assertThat(blockerCodes().stream().map(HostedImportProtoMapper::toBlocker))
            .doesNotHaveDuplicates()
            .containsExactlyInAnyOrderElementsOf(Arrays.stream(HostedImportBlocker.values())
                .filter(blocker -> blocker != HostedImportBlocker.HOSTED_IMPORT_BLOCKER_UNSPECIFIED
                    && blocker != HostedImportBlocker.UNRECOGNIZED)
                .toList());
    }

    private static List<String> blockerCodes() {
        Stream<String> eligibility = Stream.of(ImportEligibility.SETUP_COMPLETED, ImportEligibility.ALREADY_IMPORTED,
            ImportEligibility.HAS_PUNISHMENTS, ImportEligibility.HAS_STAFF, ImportEligibility.HAS_ARTICLES);
        Stream<String> maintenance = Arrays.stream(MaintenanceKind.values())
            .map(running -> MaintenanceConflicts.between(MaintenanceKind.HOSTED_IMPORT, running))
            .flatMap(Optional::stream)
            .map(MaintenanceConflict::code);
        return Stream.concat(eligibility, maintenance).distinct().toList();
    }
}
