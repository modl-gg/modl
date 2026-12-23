package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AIModerationSettingsServiceTest {
    private static final String SETTINGS_TYPE = "aiModerationSettings";
    private static final String ACTOR = "admin@example.com";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private AIModerationSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new AIModerationSettingsService(kit.documents(), mock(AiPunishmentEligibility.class), audits.auditor());
        service.updateAIModerationSettings(kit.server(), ACTOR,0, settings(true, true, Map.of("6", config("6"), "7", config("7"))));
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void updateDeletesConfigsAbsentFromRequest() {
        VersionedSettings<AIModerationSettings> saved =
            service.updateAIModerationSettings(kit.server(), ACTOR,1, settings(true, true, Map.of("6", config("6"))));

        assertThat(saved.version()).isEqualTo(2);
        assertThat(saved.data().getAiPunishmentConfigs()).containsOnlyKeys("6");
        assertThat(service.getAIModerationSettings(kit.server())).isEqualTo(saved.data());
    }

    @Test
    void updateWithEmptyConfigsDeletesAllConfigs() {
        service.updateAIModerationSettings(kit.server(), ACTOR,1, settings(true, false, Map.of()));

        AIModerationSettings stored = service.getAIModerationSettings(kit.server());
        assertThat(stored.getAiPunishmentConfigs()).isEmpty();
        assertThat(stored.isEnableAIReview()).isTrue();
        assertThat(stored.isEnableAutomatedActions()).isFalse();
    }

    @Test
    void updatePersistsTogglesAlongsideReplacedConfigs() {
        service.updateAIModerationSettings(kit.server(), ACTOR,1, settings(false, true, Map.of("6", config("6"), "9", config("9"))));

        AIModerationSettings stored = service.getAIModerationSettings(kit.server());
        assertThat(stored.getAiPunishmentConfigs()).containsOnlyKeys("6", "9");
        assertThat(stored.isEnableAIReview()).isFalse();
        assertThat(stored.isEnableAutomatedActions()).isTrue();
        assertThat(kit.stored(SETTINGS_TYPE)).containsEntry("enableAIReview", false);
    }

    @Test
    void turningOnAutomatedActionsIsAuditedWithoutTheDescriptions() {
        service.updateAIModerationSettings(kit.server(), ACTOR, 1, settings(true, false, Map.of("6", config("6"), "7", config("7"))));
        int earlier = audits.entries().size();

        service.updateAIModerationSettings(kit.server(), ACTOR, 2, settings(true, true, Map.of("6", config("6"), "7", config("7"))));

        assertThat(audits.entries()).hasSize(earlier + 1)
            .last().isEqualTo(new CommittedAudits.Entry(ACTOR, "Changed AI moderation settings: automated actions"));
    }

    @Test
    void anUnchangedSaveRecordsNothing() {
        int earlier = audits.entries().size();

        service.updateAIModerationSettings(kit.server(), ACTOR, 1, settings(true, true, Map.of("6", config("6"), "7", config("7"))));

        assertThat(audits.entries()).hasSize(earlier);
    }

    @Test
    void changingTheEnabledTypesOrADescriptionNamesTheChangeButNotTheText() {
        int earlier = audits.entries().size();
        AIModerationSettings.AIPunishmentConfig reworded = config("7");
        reworded.setAiDescription("A secret reworded description");

        service.updateAIModerationSettings(kit.server(), ACTOR, 1, settings(true, true, Map.of("7", reworded)));

        assertThat(audits.entries()).hasSize(earlier + 1);
        assertThat(audits.descriptions().getLast()).contains("AI punishment types", "AI punishment descriptions")
            .doesNotContain("secret", "Description");
    }

    @Test
    void aConfigKeyedByAnotherTypeThanItsIdIsRefusedAndNothingIsStored() {
        assertThatThrownBy(() -> service.updateAIModerationSettings(kit.server(), ACTOR, 1,
            settings(true, true, Map.of("8", config("6")))))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(AiPunishmentConfigKeys.INVALID);

        assertThat(service.getAIModerationSettingsState(kit.server()).version()).isEqualTo(1);
        assertThat(service.getAIModerationSettings(kit.server()).getAiPunishmentConfigs()).containsOnlyKeys("6", "7");
    }

    @Test
    void aConfigWithANonCanonicalOrdinalIdIsRefused() {
        for (String id : new String[] {"chat", "06", "-1", "1234567890"}) {
            assertThatThrownBy(() -> service.updateAIModerationSettings(kit.server(), ACTOR, 1,
                settings(true, true, Map.of(id, config(id)))))
                .isInstanceOf(ValidationException.class)
                .extracting("machineCode")
                .isEqualTo(AiPunishmentConfigKeys.INVALID);
        }
    }

    @Test
    void theVoiceFieldsStartOff() {
        AIModerationSettings stored = service.getAIModerationSettings(kit.server());

        assertThat(stored.getReportTranscription()).isEqualTo(ReportTranscriptionMode.OFF);
        assertThat(stored.isAnalyzeVoiceReports()).isFalse();
        assertThat(stored.isAllowAutomatedActionsFromVoice()).isFalse();
    }

    @Test
    void theDataFlowChangeKeepsThePolicyAndAnAbsentFieldKeepsItsValue() {
        service.updateDataFlow(kit.server(), ACTOR, 1, ReportTranscriptionMode.ON_OPEN, true);
        VersionedSettings<AIModerationSettings> saved = service.updateDataFlow(kit.server(), ACTOR, 2, null, false);

        assertThat(saved.data().getReportTranscription()).isEqualTo(ReportTranscriptionMode.ON_OPEN);
        assertThat(saved.data().isAnalyzeVoiceReports()).isFalse();
        assertThat(saved.data().isEnableAIReview()).isTrue();
        assertThat(saved.data().getAiPunishmentConfigs()).containsOnlyKeys("6", "7");
        assertThat(audits.descriptions()).contains("Changed AI moderation settings: report transcription, voice report analysis");
    }

    @Test
    void thePolicyChangeKeepsTheDataFlowAndTheVoiceActionSwitchUnlessItIsSent() {
        service.updateDataFlow(kit.server(), ACTOR, 1, ReportTranscriptionMode.AUTO, true);
        service.updateAIModerationSettings(kit.server(), ACTOR, 2, settings(true, true, Map.of("6", config("6"))), true);

        VersionedSettings<AIModerationSettings> saved =
            service.updateAIModerationSettings(kit.server(), ACTOR, 3, settings(false, true, Map.of("6", config("6"))));

        assertThat(saved.data().getReportTranscription()).isEqualTo(ReportTranscriptionMode.AUTO);
        assertThat(saved.data().isAnalyzeVoiceReports()).isTrue();
        assertThat(saved.data().isAllowAutomatedActionsFromVoice()).isTrue();
        assertThat(saved.data().isEnableAIReview()).isFalse();
        assertThat(audits.descriptions()).anyMatch(summary -> summary.contains("automated actions from voice"));
    }

    private static AIModerationSettings settings(boolean review, boolean automated,
                                                 Map<String, AIModerationSettings.AIPunishmentConfig> configs) {
        return AIModerationSettings.builder()
            .enableAIReview(review)
            .enableAutomatedActions(automated)
            .aiPunishmentConfigs(configs)
            .build();
    }

    private static AIModerationSettings.AIPunishmentConfig config(String id) {
        return AIModerationSettings.AIPunishmentConfig.builder()
            .id(id)
            .name("Config " + id)
            .aiDescription("Description " + id)
            .enabled(true)
            .build();
    }
}
