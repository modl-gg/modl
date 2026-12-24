package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.database.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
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
        service = new AIModerationSettingsService(kit.documents(), mock(AiPunishmentEligibility.class), audits.auditor(), ReadyVoiceReports.INSTANCE);
        service.update(kit.server(), ACTOR, 0, SettingsFieldGroup.POLICY, settings(true, true, Map.of("6", config("6"), "7", config("7"))));
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void updateDeletesConfigsAbsentFromRequest() {
        VersionedSettings<AIModerationSettings> saved =
            service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY, settings(true, true, Map.of("6", config("6"))));

        assertThat(saved.version()).isEqualTo(2);
        assertThat(saved.data().getAiPunishmentConfigs()).containsOnlyKeys("6");
        assertThat(service.getAIModerationSettings(kit.server())).isEqualTo(saved.data());
    }

    @Test
    void updateWithEmptyConfigsDeletesAllConfigs() {
        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY, settings(true, false, Map.of()));

        AIModerationSettings stored = service.getAIModerationSettings(kit.server());
        assertThat(stored.getAiPunishmentConfigs()).isEmpty();
        assertThat(stored.isEnableAIReview()).isTrue();
        assertThat(stored.isEnableAutomatedActions()).isFalse();
    }

    @Test
    void updatePersistsTogglesAlongsideReplacedConfigs() {
        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY, settings(false, true, Map.of("6", config("6"), "9", config("9"))));

        AIModerationSettings stored = service.getAIModerationSettings(kit.server());
        assertThat(stored.getAiPunishmentConfigs()).containsOnlyKeys("6", "9");
        assertThat(stored.isEnableAIReview()).isFalse();
        assertThat(stored.isEnableAutomatedActions()).isTrue();
        assertThat(kit.stored(SETTINGS_TYPE)).containsEntry("enableAIReview", false);
    }

    @Test
    void turningOnAutomatedActionsIsAuditedWithoutTheDescriptions() {
        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY, settings(true, false, Map.of("6", config("6"), "7", config("7"))));
        int earlier = audits.entries().size();

        service.update(kit.server(), ACTOR, 2, SettingsFieldGroup.POLICY, settings(true, true, Map.of("6", config("6"), "7", config("7"))));

        assertThat(audits.entries()).hasSize(earlier + 1)
            .last().isEqualTo(new CommittedAudits.Entry(ACTOR, "Changed AI moderation settings: automated actions"));
    }

    @Test
    void anUnchangedSaveRecordsNothing() {
        int earlier = audits.entries().size();

        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY, settings(true, true, Map.of("6", config("6"), "7", config("7"))));

        assertThat(audits.entries()).hasSize(earlier);
    }

    @Test
    void changingTheEnabledTypesOrADescriptionNamesTheChangeButNotTheText() {
        int earlier = audits.entries().size();
        AIModerationSettings.AIPunishmentConfig reworded = config("7");
        reworded.setAiDescription("A secret reworded description");

        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY, settings(true, true, Map.of("7", reworded)));

        assertThat(audits.entries()).hasSize(earlier + 1);
        assertThat(audits.descriptions().getLast()).contains("AI punishment types", "AI punishment descriptions")
            .doesNotContain("secret", "Description");
    }

    @Test
    void aConfigKeyedByAnotherTypeThanItsIdIsRefusedAndNothingIsStored() {
        assertThatThrownBy(() -> service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY,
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
            assertThatThrownBy(() -> service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY,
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
        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.DATA_FLOW, dataFlow(ReportTranscriptionMode.ON_OPEN, true));
        VersionedSettings<AIModerationSettings> saved = service.update(kit.server(), ACTOR, 2, SettingsFieldGroup.DATA_FLOW, dataFlow(null, false));

        assertThat(saved.data().getReportTranscription()).isEqualTo(ReportTranscriptionMode.ON_OPEN);
        assertThat(saved.data().isAnalyzeVoiceReports()).isFalse();
        assertThat(saved.data().isEnableAIReview()).isTrue();
        assertThat(saved.data().getAiPunishmentConfigs()).containsOnlyKeys("6", "7");
        assertThat(audits.descriptions()).contains("Changed AI moderation settings: report transcription, voice report analysis");
    }

    @Test
    void thePolicyChangeKeepsTheDataFlowAndTheVoiceActionSwitchUnlessItIsSent() {
        service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.DATA_FLOW, dataFlow(ReportTranscriptionMode.AUTO, true));
        service.update(kit.server(), ACTOR, 2, SettingsFieldGroup.POLICY, settings(true, true, Map.of("6", config("6"))).toBuilder().allowAutomatedActionsFromVoice(true).build());

        VersionedSettings<AIModerationSettings> saved =
            service.update(kit.server(), ACTOR, 3, SettingsFieldGroup.POLICY, settings(false, true, Map.of("6", config("6"))));

        assertThat(saved.data().getReportTranscription()).isEqualTo(ReportTranscriptionMode.AUTO);
        assertThat(saved.data().isAnalyzeVoiceReports()).isTrue();
        assertThat(saved.data().isAllowAutomatedActionsFromVoice()).isTrue();
        assertThat(saved.data().isEnableAIReview()).isFalse();
        assertThat(audits.descriptions()).anyMatch(summary -> summary.contains("automated actions from voice"));
    }

    @Test
    void theAcknowledgementIsRecordedOnlyWithTheChangeThatTurnsTranscriptionOn() {
        UnacknowledgedVoiceReports readiness = new UnacknowledgedVoiceReports();
        AIModerationSettingsService unacknowledged = new AIModerationSettingsService(kit.documents(), mock(AiPunishmentEligibility.class),
            audits.auditor(), readiness);
        List<AcknowledgementInput> accepted = List.of(new AcknowledgementInput(AcknowledgementKind.REPORT_TRANSCRIPTION,
            AcknowledgementKind.REPORT_TRANSCRIPTION.textRevision()));

        assertThatThrownBy(() -> unacknowledged.update(kit.server(), ACTOR, 7, SettingsFieldGroup.DATA_FLOW,
            dataFlow(ReportTranscriptionMode.AUTO, false), accepted)).isInstanceOf(StaleClientVersionException.class);
        unacknowledged.update(kit.server(), ACTOR, 1, SettingsFieldGroup.DATA_FLOW, dataFlow(null, false), accepted);
        assertThat(readiness.recorded).isEmpty();

        unacknowledged.update(kit.server(), ACTOR, 1, SettingsFieldGroup.DATA_FLOW, dataFlow(ReportTranscriptionMode.AUTO, false), accepted);

        assertThat(readiness.recorded).isNotEmpty().allSatisfy(inputs -> assertThat(inputs).isEqualTo(accepted));
    }

    @Test
    void eachRouteRefusesAFieldOfTheOtherGroupAndStoresNothing() {
        List<AiModerationSettingsChange> policyFields = List.of(
            AiModerationSettingsChange.builder().enableAIReview(false).build(),
            AiModerationSettingsChange.builder().enableAutomatedActions(false).build(),
            AiModerationSettingsChange.builder().aiPunishmentConfigs(Map.of("6", config("6"))).build(),
            AiModerationSettingsChange.builder().allowAutomatedActionsFromVoice(true).build());
        List<AiModerationSettingsChange> dataFlowFields = List.of(
            AiModerationSettingsChange.builder().reportTranscription(ReportTranscriptionMode.AUTO).build(),
            AiModerationSettingsChange.builder().analyzeVoiceReports(true).build());

        policyFields.forEach(change -> refused(SettingsFieldGroup.DATA_FLOW, change));
        dataFlowFields.forEach(change -> refused(SettingsFieldGroup.POLICY, change));

        assertThat(service.getAIModerationSettingsState(kit.server()).version()).isEqualTo(1);
    }

    @Test
    void aPolicyChangeWithoutTheSwitchesKeepsThem() {
        VersionedSettings<AIModerationSettings> saved = service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY,
            AiModerationSettingsChange.builder().aiPunishmentConfigs(Map.of("6", config("6"))).build());

        assertThat(saved.data().isEnableAIReview()).isTrue();
        assertThat(saved.data().isEnableAutomatedActions()).isTrue();
        assertThat(saved.data().getAiPunishmentConfigs()).containsOnlyKeys("6");
    }

    @Test
    void aPolicyChangeWithoutTheConfigsKeepsThem() {
        VersionedSettings<AIModerationSettings> saved = service.update(kit.server(), ACTOR, 1, SettingsFieldGroup.POLICY,
            AiModerationSettingsChange.builder().enableAutomatedActions(false).build());

        assertThat(saved.data().isEnableAutomatedActions()).isFalse();
        assertThat(saved.data().getAiPunishmentConfigs()).containsOnlyKeys("6", "7");
    }

    private static final class UnacknowledgedVoiceReports implements VoiceReportReadiness {
        private final List<List<AcknowledgementInput>> recorded = new ArrayList<>();

        @Override
        public boolean transcriptionReady() {
            return true;
        }

        @Override
        public boolean analysisReady() {
            return true;
        }

        @Override
        public boolean voiceActionsSupported() {
            return true;
        }

        @Override
        public ProcessingAcknowledgements acknowledgements() {
            return ProcessingAcknowledgements.NONE;
        }

        @Override
        public void acknowledge(String actorEmail, List<AcknowledgementInput> inputs) {
            recorded.add(inputs);
        }
    }

    private void refused(SettingsFieldGroup group, AiModerationSettingsChange change) {
        assertThatThrownBy(() -> service.update(kit.server(), ACTOR, 1, group, change))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(SettingsFailures.SETTINGS_FIELD_OUTSIDE_GROUP);
    }

    private static AiModerationSettingsChange dataFlow(@Nullable ReportTranscriptionMode mode, boolean analyzeVoiceReports) {
        return AiModerationSettingsChange.builder().reportTranscription(mode).analyzeVoiceReports(analyzeVoiceReports).build();
    }

    private static AiModerationSettingsChange settings(boolean review, boolean automated,
                                                       Map<String, AIModerationSettings.AIPunishmentConfig> configs) {
        return AiModerationSettingsChange.builder()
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
