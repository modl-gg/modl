package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.player.service.MuteRuleChangePublisher;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.data.SettingsType;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AiPunishmentTypeReferencesTest {
    private static final String ACTOR = "owner@example.com";
    private static final String AI_SETTINGS = SettingsType.AI_MODERATION.id();
    private static final int ANTI_SOCIAL = 7;
    private static final int TARGETING = 8;
    private static final int BAD_CONTENT = 9;

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private PunishmentTypeCatalog catalog;
    private AIModerationSettingsService aiSettings;
    private PunishmentTypeEditor editor;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        catalog = kit.catalog();
        aiSettings = new AIModerationSettingsService(kit.documents(),
            new AiPunishmentEligibility(new PunishmentTypeService(catalog)), mock(PanelActionAuditor.class), ReadyVoiceReports.INSTANCE);
        editor = new PunishmentTypeEditor(catalog, kit.timestamps(), kit.unitOfWork(), aiSettings, mock(MuteRuleChangePublisher.class));
        editor.seedDefaultTypes(kit.server());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void deletingATypeTheAiUsesRemovesItsConfigAndLaterSavesSucceed() {
        long version = save(0, false, configs(ANTI_SOCIAL, true, TARGETING, true)).version();

        assertThat(editor.deletePunishmentType(kit.server(), TARGETING)).isTrue();

        VersionedSettings<AIModerationSettings> afterDelete = aiSettings.getAIModerationSettingsState(kit.server());
        assertThat(afterDelete.version()).isEqualTo(version + 1);
        assertThat(afterDelete.data().getAiPunishmentConfigs()).containsOnlyKeys(String.valueOf(ANTI_SOCIAL));

        VersionedSettings<AIModerationSettings> saved =
            save(afterDelete.version(), true, afterDelete.data().getAiPunishmentConfigs());
        assertThat(saved.data().isEnableAutomatedActions()).isTrue();
    }

    @Test
    void deletingATypeTheAiDoesNotUseLeavesTheAiSettingsUntouched() {
        long version = save(0, false, configs(ANTI_SOCIAL, true, TARGETING, true)).version();

        editor.deletePunishmentType(kit.server(), BAD_CONTENT);

        assertThat(kit.version(AI_SETTINGS)).isEqualTo(version);
    }

    @Test
    void deletingADefaultTypeBeforeTheAiSettingsWereSavedDropsItFromTheDefaults() {
        editor.deletePunishmentType(kit.server(), ANTI_SOCIAL);

        assertThat(aiSettings.getAIModerationSettings(kit.server()).getAiPunishmentConfigs()).containsOnlyKeys("6");
    }

    @Test
    void resettingTheTypesForgetsTheConfigsOfRemovedCustomTypes() {
        int custom = editor.createPunishmentType(kit.server(),
            PunishmentType.builder().name("Griefing").category("Gameplay").build()).getOrdinal();
        Map<String, AIPunishmentConfig> configs = configs(ANTI_SOCIAL, true, TARGETING, true);
        configs.put(String.valueOf(custom), config(custom, true));
        kit.store(AI_SETTINGS, SettingsCodec.toDocument(AIModerationSettings.builder().aiPunishmentConfigs(configs).build()));

        editor.resetToDefaults(kit.server());

        assertThat(aiSettings.getAIModerationSettings(kit.server()).getAiPunishmentConfigs())
            .containsOnlyKeys(String.valueOf(ANTI_SOCIAL), String.valueOf(TARGETING));
    }

    @Test
    void aTypeThatBecameIneligibleAfterItWasEnabledDoesNotBlockUnrelatedSaves() {
        long version = save(0, false, configs(ANTI_SOCIAL, true, TARGETING, true)).version();
        PunishmentType targeting = catalog.snapshot().find(TARGETING).orElseThrow();
        editor.updatePunishmentType(kit.server(), TARGETING, targeting.toBuilder().permanentUntilUsernameChange(true).build());

        VersionedSettings<AIModerationSettings> toggled = save(version, true, configs(ANTI_SOCIAL, true, TARGETING, true));
        assertThat(toggled.data().isEnableAutomatedActions()).isTrue();

        long disabled = save(toggled.version(), true, configs(ANTI_SOCIAL, true, TARGETING, false)).version();
        assertThatThrownBy(() -> save(disabled, true, configs(ANTI_SOCIAL, true, TARGETING, true)))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(AiPunishmentEligibility.INELIGIBLE);
        assertThat(kit.version(AI_SETTINGS)).isEqualTo(disabled);
    }

    private VersionedSettings<AIModerationSettings> save(long version, boolean automated, Map<String, AIPunishmentConfig> configs) {
        return aiSettings.update(kit.server(), ACTOR, version, SettingsFieldGroup.POLICY, AiModerationSettingsChange.builder()
            .enableAIReview(true)
            .enableAutomatedActions(automated)
            .aiPunishmentConfigs(configs)
            .build());
    }

    private static Map<String, AIPunishmentConfig> configs(int first, boolean firstEnabled, int second, boolean secondEnabled) {
        Map<String, AIPunishmentConfig> configs = new LinkedHashMap<>();
        configs.put(String.valueOf(first), config(first, firstEnabled));
        configs.put(String.valueOf(second), config(second, secondEnabled));
        return configs;
    }

    private static AIPunishmentConfig config(int ordinal, boolean enabled) {
        return AIPunishmentConfig.builder()
            .id(String.valueOf(ordinal))
            .name("Type " + ordinal)
            .aiDescription("About " + ordinal)
            .enabled(enabled)
            .build();
    }
}
