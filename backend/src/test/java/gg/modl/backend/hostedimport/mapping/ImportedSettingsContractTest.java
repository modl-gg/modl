package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.model.IssueLog;
import gg.modl.backend.hostedimport.storage.ImportedUrls;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import jakarta.validation.Validation;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportedSettingsContractTest {
    private static final String FIXTURE = "gg/modl/proto/fixtures/hosted-import-settings.txt";

    @TempDir
    Path directory;

    @Test
    void thePanelNamesEveryImportedSettingTheBackendCanReportAsUnreadable() throws IOException {
        try (InputStream input = ImportedSettingsContractTest.class.getClassLoader().getResourceAsStream(FIXTURE)) {
            assertThat(input).isNotNull();
            List<String> pinned = Arrays.stream(new String(input.readAllBytes(), StandardCharsets.UTF_8).split("\n"))
                .filter(line -> !line.isEmpty())
                .toList();
            assertThat(SettingsImport.IMPORTED).containsExactlyInAnyOrderElementsOf(pinned);
        }
    }

    @Test
    void theFormerCustomPointsOfAnArchivedTypeKeepCountingAtEverySeverity() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"punishmentTypes\",\"data\":["
                + "{\"_id\":30,\"ordinal\":30,\"name\":\"Griefing\",\"category\":\"Gameplay\",\"customPoints\":4,"
                + "\"points\":{\"low\":1,\"regular\":2,\"severe\":3}},"
                + "{\"_id\":31,\"ordinal\":31,\"name\":\"Spam\",\"category\":\"Social\",\"customPoints\":5,"
                + "\"singleSeverityPunishment\":true,\"singleSeverityPoints\":2}]}"), directory);

        ImportedTypes types = plannedTypes(index);

        for (String severity : List.of("low", "regular", "severe")) {
            assertThat(types.byOrdinal(30)).extracting(type -> type.getPointsForSeverity(severity)).isEqualTo(4);
            assertThat(types.byOrdinal(31)).extracting(type -> type.getPointsForSeverity(severity)).isEqualTo(5);
        }
        assertThat(types.byOrdinal(30)).extracting(PunishmentType::getCustomPoints).isNull();
        assertThat(types.byOrdinal(31)).extracting(PunishmentType::getCustomPoints).isNull();
    }

    @Test
    void anArchivedCoreTypeWithoutTheSilentSettingTakesItsBuiltInDefault() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"punishmentTypes\",\"data\":["
                + "{\"id\":2,\"ordinal\":2,\"name\":\"Manual Ban\",\"category\":\"Administrative\"},"
                + "{\"id\":4,\"ordinal\":4,\"name\":\"Linked Ban\",\"category\":\"Administrative\"}]}"), directory);

        ImportedTypes types = plannedTypes(index);

        assertThat(types.byOrdinal(4)).extracting(PunishmentType::getStaffDescription).isNull();
        assertThat(types.byOrdinal(4)).extracting(PunishmentType::silentByDefault).isEqualTo(true);
        assertThat(types.byOrdinal(2)).extracting(PunishmentType::silentByDefault).isEqualTo(false);
    }

    private static ImportedTypes plannedTypes(ArchiveIndex index) {
        IssueLog issues = new IssueLog();
        return new SettingsImport(index, Validation.buildDefaultValidatorFactory().getValidator(),
            new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues), new ImportFit(issues))
            .plan(DefaultPunishmentTypes.getAll()).types();
    }
}
