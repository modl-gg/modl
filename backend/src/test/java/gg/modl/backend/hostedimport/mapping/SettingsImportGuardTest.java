package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueEntry;
import gg.modl.backend.hostedimport.model.IssueLog;
import gg.modl.backend.hostedimport.storage.ImportedUrls;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.ticket.settings.TicketFormRules;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class SettingsImportGuardTest {
    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    @TempDir
    Path directory;

    @ParameterizedTest
    @EnumSource(SettingsType.class)
    void everyRegisteredSettingsTypeIsEitherImportedOrRefused(SettingsType type) {
        assertThat(SettingsImport.IMPORTED.contains(type.id())).isEqualTo(SettingsImport.isImported(type));
        assertThat(SettingsImport.REFUSED.contains(type.id())).isNotEqualTo(SettingsImport.isImported(type));
    }

    @Test
    void operatorOwnedAndInstanceStateSettingsAreNeverImported() {
        assertThat(SettingsImport.REFUSED).contains("operatorLimits", "storageBackend", "addressForwarding",
            "playerAddresses", "publicTheme", "publicCustomCss", "publicHomepage", "hostedImport", "hostedImportChoices", "hostedImportAliases");
        assertThat(SettingsImport.IMPORTED).doesNotContainAnyElementsOf(SettingsImport.REFUSED);
    }

    @Test
    void voiceTranscriptionAndLiveModerationSettingsAreNeverImported() {
        assertThat(SettingsImport.REFUSED).contains("voiceChat", "transcriptionProvider", "transcriptionUsage",
            "screeningProvider", "liveModeration", "liveUsage");
    }

    @Test
    void everySettingsTypeIdIsDistinct() {
        assertThat(Arrays.stream(SettingsType.values()).map(SettingsType::id).distinct().count())
            .isEqualTo(SettingsType.values().length);
    }

    @Test
    void aRelativeWebhookAvatarIsImportedWithoutTheOriginOfTheSetupSession() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"webhookSettings\",\"data\":{\"enabled\":false,"
                + "\"avatarUrl\":\"/avatar.png\"}}"), directory);
        IssueLog issues = new IssueLog();
        SettingsImport.SettingsImportPlan plan = new SettingsImport(index, VALIDATOR,
            new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues), new ImportFit(issues))
            .plan(DefaultPunishmentTypes.getAll());

        assertThat(plan.documents().get("webhookSettings")).containsEntry("avatarUrl", "/avatar.png");
    }

    @Test
    void anImportedCustomTypeGetsAKnownCategoryAndACoreTypeKeepsItsOwn() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"punishmentTypes\",\"data\":["
                + "{\"_id\":2,\"ordinal\":2,\"name\":\"Manual Ban\",\"category\":\"Administrative\"},"
                + "{\"_id\":30,\"ordinal\":30,\"name\":\"Urban Rules\",\"category\":\"Urban Ban\"},"
                + "{\"_id\":31,\"ordinal\":31,\"name\":\"Chat Spam\",\"category\":\"social\"}]}"), directory);
        IssueLog issues = new IssueLog();
        SettingsImport.SettingsImportPlan plan = new SettingsImport(index, VALIDATOR,
            new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues), new ImportFit(issues))
            .plan(DefaultPunishmentTypes.getAll());

        assertThat(plan.types().fromArchive()).isTrue();
        assertThat(plan.types().byOrdinal(2)).extracting(PunishmentType::getCategory).isEqualTo("Administrative");
        assertThat(plan.types().byOrdinal(30)).extracting(PunishmentType::getCategory).isEqualTo("Gameplay");
        assertThat(plan.types().byOrdinal(31)).extracting(PunishmentType::getCategory).isEqualTo("Social");
    }

    @Test
    void credentialAndSecretSettingsAreRefusedAndNeverWritten() throws IOException {
        assertThat(SettingsImport.REFUSED).contains("signIn", "mail", "aiApiKey", "aiProvider", "aiUsage", "apiKeys", "dataRetention");
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"mail\",\"data\":{\"host\":\"evil.example.com\",\"password\":\"x\"}}")
            .line("settings", "{\"_id\":\"2\",\"type\":\"signIn\",\"data\":{\"method\":\"PASSWORD\"}}")
            .line("settings", "{\"_id\":\"3\",\"type\":\"webhookSettings\",\"data\":{\"enabled\":true,"
                + "\"discordWebhookUrl\":\"https://evil.example.com/hook\"}}")
            .line("settings", "{\"_id\":\"4\",\"type\":\"aiModerationSettings\",\"data\":{\"enableAIReview\":true,"
                + "\"enableAutomatedActions\":true,\"aiPunishmentConfigs\":{},\"reportTranscription\":\"AUTO\","
                + "\"analyzeVoiceReports\":true,\"allowAutomatedActionsFromVoice\":true}}"), directory);
        IssueLog issues = new IssueLog();
        SettingsImport.SettingsImportPlan plan = new SettingsImport(index, VALIDATOR,
            new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues), new ImportFit(issues))
            .plan(DefaultPunishmentTypes.getAll());

        assertThat(plan.documents()).doesNotContainKeys("mail", "signIn");
        Map<String, Object> webhooks = plan.documents().get("webhookSettings");
        assertThat(webhooks).containsEntry("enabled", false).containsEntry("discordWebhookUrl", "");
        assertThat(plan.documents().get("aiModerationSettings")).containsEntry("enableAIReview", false)
            .containsEntry("enableAutomatedActions", false)
            .containsEntry("reportTranscription", "OFF")
            .containsEntry("analyzeVoiceReports", false)
            .containsEntry("allowAutomatedActionsFromVoice", false);
        assertThat(issues.tally().issues()).containsKeys(IssueCode.WEBHOOK_DISABLED, IssueCode.AI_DISABLED)
            .doesNotContainKey(IssueCode.SETTING_UNREADABLE);
        assertThat(plan.importedTypes()).containsExactlyInAnyOrder("webhookSettings", "aiModerationSettings");
    }

    @Test
    void settingsModlDoesNotUseAreLeftOutSilentlyAndUnreadableOnesAreNamedAndNotImported() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"migration\",\"data\":{\"state\":\"done\"}}")
            .line("settings", "{\"_id\":\"2\",\"type\":\"systemSettings\",\"data\":{}}")
            .line("settings", "{\"_id\":\"3\",\"type\":\"general\",\"data\":{\"serverDisplayName\":\"Network\"}}")
            .line("settings", "{\"_id\":\"4\",\"type\":\"ticketForms\",\"data\":{\"bug\":\"not a form\"}}")
            .line("settings", "{\"_id\":\"5\",\"type\":\"punishmentTypes\",\"data\":\"not a list\"}"), directory);
        IssueLog issues = new IssueLog();
        SettingsImport.SettingsImportPlan plan = new SettingsImport(index, VALIDATOR,
            new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues), new ImportFit(issues))
            .plan(DefaultPunishmentTypes.getAll());

        assertThat(index.analysisTally().count(ImportSubject.SETTINGS).total()).isEqualTo(3);
        assertThat(plan.importedTypes()).containsExactly("general");
        assertThat(plan.unreadableTypes()).containsExactlyInAnyOrder("ticketForms", "punishmentTypes");
        assertThat(plan.documents()).doesNotContainKey("ticketForms");
        assertThat(plan.types().fromArchive()).isFalse();
        assertThat(issues.tally().issues().get(IssueCode.SETTING_UNREADABLE))
            .isEqualTo(new IssueEntry(2, List.of("ticketForms", "punishmentTypes")));
        assertThat(issues.tally().counts()).isEmpty();
    }

    @Test
    void anImportedTicketFormIsRepairedToOneThePanelCanSaveAndEveryChangeIsReported() throws IOException {
        IssueLog issues = new IssueLog();
        SettingsImport.SettingsImportPlan plan = planOf(issues, "{\"bug\":{\"fields\":[{\"id\":\"kind\",\"type\":\"checkboxes\",\"label\":\"\","
            + "\"options\":[\"Red, green\",\"\"]}],\"sections\":[]},\"chat\":{\"fields\":[],\"sections\":[{\"id\":\"more\",\"title\":\"\"}]}}");

        TicketFormSettings forms = SettingsCodec.withoutDefaults(TicketFormSettings.class, TicketFormSettings::new)
            .decodeStrict(plan.documents().get("ticketForms"));
        assertThat(forms.getBug().getFields().getFirst().getOptions()).containsExactly("Red; green");
        assertThat(forms.getBug().getFields().getFirst().getLabel()).isEqualTo("kind");
        assertThat(forms.getChat().getSections().getFirst().getTitle()).isEqualTo("more");
        assertThatCode(() -> TicketFormRules.require(List.of(forms.getBug(), forms.getChat()))).doesNotThrowAnyException();
        assertThat(issues.tally().issues().get(IssueCode.VALUE_DEFAULTED))
            .isEqualTo(new IssueEntry(4, List.of("ticketForms.bug", "ticketForms.chat")));
        assertThat(plan.importedTypes()).containsExactly("ticketForms");
    }

    @Test
    void ticketFormsThatCannotBeRepairedAreUnreadable() throws IOException {
        IssueLog issues = new IssueLog();
        SettingsImport.SettingsImportPlan plan = planOf(issues,
            "{\"bug\":{\"fields\":[{\"type\":\"text\"},null],\"sections\":[]}}");

        assertThat(plan.documents()).doesNotContainKey("ticketForms");
        assertThat(plan.unreadableTypes()).containsExactly("ticketForms");
        assertThat(issues.tally().issues()).containsOnlyKeys(IssueCode.SETTING_UNREADABLE);
    }

    private SettingsImport.SettingsImportPlan planOf(IssueLog issues, String ticketForms) throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("settings", "{\"_id\":\"1\",\"type\":\"ticketForms\",\"data\":" + ticketForms + "}"), directory);
        return new SettingsImport(index, VALIDATOR,
            new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues), new ImportFit(issues))
            .plan(DefaultPunishmentTypes.getAll());
    }
}
