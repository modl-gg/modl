package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.database.unit.TransactionalUnitOfWork;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.instance.ParallelCalls.Outcome;
import gg.modl.backend.instance.ParallelCalls;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettings;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.webhook.settings.WebhookSettings;
import gg.modl.backend.webhook.settings.WebhookSettingsChange;
import gg.modl.backend.settings.repository.SettingsRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.webhook.DiscordWebhookDelivery;
import gg.modl.backend.webhook.WebhookDeliveryStatus;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.io.TempDir;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiModerationSettingsChange;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
import gg.modl.backend.ai.settings.ReadyVoiceReports;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.retention.settings.DataRetentionChange;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.webhook.settings.WebhookSettingsService;

class SettingsVersioningContractTest {
    private static final String TYPE = "example";
    private static final String COUNT = "count";
    private static final String MALFORMED = "{\"chatLogDays\":\"garbage!!";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void documentsRoundTripNestedValuesUnicodeAndKeysWithDotsAndDollars(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            Map<String, Object> document = Map.of("a.b", Map.of("$c", List.of(1, "zwei", true)), "name", "Grüße 🎮");

            SettingsDocumentService.RawSettingsState saved = kit.documents().updateExpecting(TYPE, 0, current -> document);

            assertThat(saved.data()).isEqualTo(document);
            assertThat(saved.version()).isEqualTo(1);
            assertThat(saved.updatedAt()).isEqualTo(kit.clock().instant());
            assertThat(kit.stored(TYPE)).isEqualTo(document);
        }
    }

    @SqlContractTest
    void anUnchangedDocumentKeepsItsVersionButStillRejectsAStaleOne(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.documents().updateExpecting(TYPE, 0, current -> Map.of(COUNT, 1));

            assertThat(kit.documents().updateExpecting(TYPE, 1, UnaryOperator.identity()).version()).isEqualTo(1);
            assertThatThrownBy(() -> kit.documents().updateExpecting(TYPE, 0, UnaryOperator.identity()))
                .isInstanceOfSatisfying(StaleClientVersionException.class,
                    stale -> assertThat(stale.currentVersion()).isEqualTo(1));
        }
    }

    @SqlContractTest
    void aClientVersionCanBeCheckedWithoutAChange(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.documents().requireVersion(SettingsType.REPLAYS, 0);
            kit.store(SettingsType.REPLAYS.id(), Map.of(COUNT, 1));
            long stored = kit.version(SettingsType.REPLAYS.id());

            kit.documents().requireVersion(SettingsType.REPLAYS, stored);

            assertThatThrownBy(() -> kit.documents().requireVersion(SettingsType.REPLAYS, stored - 1))
                .isInstanceOfSatisfying(StaleClientVersionException.class,
                    stale -> assertThat(stale.currentVersion()).isEqualTo(stored));
        }
    }

    @SqlContractTest
    void aRevisionOfAnUnchangedDocumentTakesANewVersionSoTheOldOneIsStale(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.documents().updateExpecting(TYPE, 0, current -> Map.of(COUNT, 1));

            SettingsDocumentService.RawSettingsState revised = kit.documents().reviseExpecting(TYPE, 1, UnaryOperator.identity());

            assertThat(revised.version()).isEqualTo(2);
            assertThat(revised.data()).containsEntry(COUNT, 1);
            assertThatThrownBy(() -> kit.documents().reviseExpecting(TYPE, 1, UnaryOperator.identity()))
                .isInstanceOfSatisfying(StaleClientVersionException.class,
                    stale -> assertThat(stale.currentVersion()).isEqualTo(2));
            assertThat(kit.version(TYPE)).isEqualTo(2);
        }
    }

    @SqlContractTest
    void aRevisionOfAMissingDocumentCreatesItsFirstVersion(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            assertThat(kit.documents().reviseExpecting(TYPE, 0, UnaryOperator.identity()).version()).isEqualTo(1);
            assertThat(kit.version(TYPE)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aStaleClientVersionFailsAfterExactlyOneAttempt(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.store(TYPE, Map.of(COUNT, 1));
            SettingsRepository repository = spy(kit.settingsRepository());

            assertThatThrownBy(() -> documents(kit, repository).updateExpecting(TYPE, 0, current -> Map.of(COUNT, 2)))
                .isInstanceOf(StaleClientVersionException.class);

            verify(repository, times(1)).find(TYPE);
            verify(repository, never()).updateIfVersion(anyString(), anyLong(), anyString());
            assertThat(kit.stored(TYPE)).containsEntry(COUNT, 1);
        }
    }

    @SqlContractTest
    void aClientWriteThatLosesTheRaceIsNotRetried(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.store(TYPE, Map.of(COUNT, 1));
            SettingsRepository repository = spy(kit.settingsRepository());
            doReturn(false).when(repository).updateIfVersion(eq(TYPE), anyLong(), anyString());

            assertThatThrownBy(() -> documents(kit, repository).updateExpecting(TYPE, 1, current -> Map.of(COUNT, 2)))
                .isInstanceOf(StaleClientVersionException.class);

            verify(repository, times(1)).updateIfVersion(eq(TYPE), anyLong(), anyString());
        }
    }

    @SqlContractTest
    void anInternalConflictIsRetriedAndSucceeds(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.store(TYPE, Map.of(COUNT, 1));
            SettingsRepository repository = spy(kit.settingsRepository());
            doReturn(false).doCallRealMethod().when(repository).updateIfVersion(eq(TYPE), anyLong(), anyString());
            AtomicInteger attempts = new AtomicInteger();

            SettingsDocumentService.RawSettingsState saved = documents(kit, repository).updateLatest(TYPE, current -> {
                attempts.incrementAndGet();
                return incremented(current);
            });

            assertThat(attempts).hasValue(2);
            assertThat(saved.version()).isEqualTo(2);
            assertThat(kit.stored(TYPE)).containsEntry(COUNT, 2);
        }
    }

    @SqlContractTest
    void anInternalConflictSurfacesAfterTheLastAttempt(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.store(TYPE, Map.of(COUNT, 1));
            SettingsRepository repository = spy(kit.settingsRepository());
            doReturn(false).when(repository).updateIfVersion(eq(TYPE), anyLong(), anyString());

            assertThatThrownBy(() -> documents(kit, repository).updateLatest(TYPE, SettingsVersioningContractTest::incremented))
                .isInstanceOf(ConcurrentUpdateException.class);

            verify(repository, times(TransactionalUnitOfWork.MAX_WRITE_ATTEMPTS)).updateIfVersion(eq(TYPE), anyLong(), anyString());
        }
    }

    @SqlContractTest
    void twoInternalWritersBothLandIncludingTheOneThatCreatesTheRow(DialectTarget target) throws Exception {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            List<Outcome<SettingsDocumentService.RawSettingsState>> outcomes = ParallelCalls.run(2,
                caller -> kit.documents().updateLatest(TYPE, SettingsVersioningContractTest::incremented));

            assertThat(outcomes).allMatch(Outcome::succeeded);
            assertThat(kit.stored(TYPE)).containsEntry(COUNT, 2);
            assertThat(kit.version(TYPE)).isEqualTo(2);
        }
    }

    @SqlContractTest
    void twoFirstSavesFromClientsNeverOverwriteEachOther(DialectTarget target) throws Exception {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            List<Outcome<SettingsDocumentService.RawSettingsState>> outcomes = ParallelCalls.run(2,
                caller -> kit.documents().updateExpecting(TYPE, 0, current -> Map.of(COUNT, caller)));

            assertExactlyOneWon(outcomes);
            assertThat(kit.version(TYPE)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void twoWebhookSavesWithTheSameVersionLetOneWinAndRefuseTheOther(DialectTarget target) throws Exception {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            WebhookSettingsService service = new WebhookSettingsService(kit.documents(), mock(DiscordWebhookDelivery.class),
                new WebhookDeliveryStatus());
            WebhookSettings loaded = service.getWebhookSettings(kit.server());
            long version = service.updateWebhookSettings(kit.server(), 0, new WebhookSettingsChange(loaded, null), write -> { }).after().version();

            List<Outcome<VersionedSettings<WebhookSettings>>> outcomes = ParallelCalls.run(2, caller ->
                service.updateWebhookSettings(kit.server(), version,
                    new WebhookSettingsChange(WebhookSettings.builder().botName("bot-" + caller).build(), null), write -> { }).after());

            assertExactlyOneWon(outcomes);
            VersionedSettings<WebhookSettings> winner =
                outcomes.stream().filter(Outcome::succeeded).map(Outcome::value).findFirst().orElseThrow();
            assertThat(service.getWebhookSettingsState(kit.server())).isEqualTo(winner);
            assertThat(winner.version()).isEqualTo(version + 1);
        }
    }

    @SqlContractTest
    void theWebhookUrlIsWriteOnlyAndKeptUnlessReplacedOrCleared(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            WebhookSettingsService service = new WebhookSettingsService(kit.documents(), mock(DiscordWebhookDelivery.class),
                new WebhookDeliveryStatus());
            String url = "https://discord.com/api/webhooks/1/secret-token";
            long version = service.updateWebhookSettings(kit.server(), 0,
                new WebhookSettingsChange(WebhookSettings.builder().botName("bot").build(), url), write -> { }).after().version();

            version = service.updateWebhookSettings(kit.server(), version,
                new WebhookSettingsChange(WebhookSettings.builder().botName("renamed").build(), null), write -> { }).after().version();
            assertThat(service.getWebhookSettings(kit.server()).getDiscordWebhookUrl()).isEqualTo(url);
            assertThat(service.getWebhookSettings(kit.server()).getBotName()).isEqualTo("renamed");

            service.updateWebhookSettings(kit.server(), version,
                new WebhookSettingsChange(WebhookSettings.builder().botName("renamed").build(), ""), write -> { });
            assertThat(service.getWebhookSettings(kit.server()).getDiscordWebhookUrl()).isEmpty();
        }
    }

    @SqlContractTest
    void anAiModerationSaveWithAnOldVersionIsRefused(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            AIModerationSettingsService service = new AIModerationSettingsService(kit.documents(), mock(AiPunishmentEligibility.class),
                mock(PanelActionAuditor.class), ReadyVoiceReports.INSTANCE);
            AiModerationSettingsChange enabled = AiModerationSettingsChange.builder().enableAIReview(true).build();
            service.update(kit.server(), "owner@example.com", 0, SettingsFieldGroup.POLICY, enabled);

            assertThatThrownBy(() -> service.update(kit.server(), "owner@example.com", 0, SettingsFieldGroup.POLICY,
                AiModerationSettingsChange.builder().build()))
                .isInstanceOf(StaleClientVersionException.class);

            assertThat(service.getAIModerationSettings(kit.server()).isEnableAIReview()).isTrue();
            assertThat(service.getAIModerationSettingsState(kit.server()).version()).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aDeletedDocumentReadsAsAbsentVersionZero(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.store(TYPE, Map.of(COUNT, 1));

            kit.documents().deleteState(TYPE);

            assertThat(kit.documents().getRawState(TYPE).exists()).isFalse();
            assertThat(kit.version(TYPE)).isZero();
        }
    }

    @SqlContractTest
    void anUnreadableCachedDocumentIsShownAsDefaultsAndNeverOverwritten(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            String type = SettingsType.PUBLIC_THEME.id();
            Map<String, Object> unreadable = Map.of(COUNT, Map.of("nested", "object"));
            kit.store(type, unreadable);
            long version = kit.version(type);
            CachedSettingsDocument<Counter> document = new CachedSettingsDocument<>(SettingsType.PUBLIC_THEME,
                SettingsCodec.withoutDefaults(Counter.class, Counter::new), kit.documents(), kit.unitOfWork());

            assertThat(document.current().getCount()).isZero();
            assertThatThrownBy(() -> document.update(counter -> counter))
                .isInstanceOfSatisfying(UnreadableSettingsException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(UnreadableSettingsException.CODE));

            assertThat(kit.stored(type)).isEqualTo(unreadable);
            assertThat(kit.version(type)).isEqualTo(version);
        }
    }

    @SqlContractTest
    void anUnreadableVersionedDocumentRefusesAPatchAndKeepsItsData(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            String type = SettingsType.STATUS_THRESHOLDS.id();
            Map<String, Object> unreadable = Map.of("social", Map.of("medium", Map.of("nested", "object")));
            kit.store(type, unreadable);
            long version = kit.version(type);
            OffenderThresholdSettingsService service = new OffenderThresholdSettingsService(kit.documents(), kit.unitOfWork(),
                kit.clock(), mock(PanelActionAuditor.class));

            assertThatThrownBy(() -> service.replaceThresholdSettings(kit.server(), "owner@example.com", version, OffenderThresholdSettings.defaults()))
                .isInstanceOf(UnreadableSettingsException.class);

            assertThat(kit.stored(type)).isEqualTo(unreadable);
            assertThat(kit.version(type)).isEqualTo(version);
        }
    }

    @SqlContractTest
    void anUnreadableVersionedDocumentRefusesAFullReplacementAndKeepsItsData(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            String type = SettingsType.AI_MODERATION.id();
            Map<String, Object> unreadable = Map.of("enableAIReview", Map.of("nested", "object"));
            kit.store(type, unreadable);
            long version = kit.version(type);
            AIModerationSettingsService service = new AIModerationSettingsService(kit.documents(), mock(AiPunishmentEligibility.class),
                mock(PanelActionAuditor.class), ReadyVoiceReports.INSTANCE);

            assertThatThrownBy(() -> service.update(kit.server(), "owner@example.com", version, SettingsFieldGroup.POLICY,
                AiModerationSettingsChange.builder().build()))
                .isInstanceOf(UnreadableSettingsException.class);

            assertThat(kit.stored(type)).isEqualTo(unreadable);
            assertThat(kit.version(type)).isEqualTo(version);
        }
    }

    @SqlContractTest
    void aVersionedDocumentThatIsNotValidJsonShowsDefaultsAndRefusesAPatch(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            String type = SettingsType.DATA_RETENTION.id();
            kit.storeText(type, MALFORMED);
            long version = kit.version(type);
            DataRetentionSettingsService service = new DataRetentionSettingsService(kit.documents(), mock(PanelActionAuditor.class));

            VersionedSettings<DataRetentionSettings> shown = service.getDataRetentionSettingsState(kit.server());

            assertThat(shown.data()).isEqualTo(DataRetentionSettings.defaults());
            assertThat(shown.version()).isEqualTo(version);
            assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), "owner@example.com", version, new DataRetentionChange(33, null, null, null, null, null)))
                .isInstanceOfSatisfying(UnreadableSettingsException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(UnreadableSettingsException.CODE));
            assertThat(kit.storedText(type)).isEqualTo(MALFORMED);
            assertThat(kit.version(type)).isEqualTo(version);
        }
    }

    @SqlContractTest
    void aCachedDocumentThatIsNotValidJsonShowsDefaultsAndIsNeverOverwritten(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            String type = SettingsType.PUBLIC_THEME.id();
            kit.storeText(type, MALFORMED);
            long version = kit.version(type);
            CachedSettingsDocument<Counter> document = new CachedSettingsDocument<>(SettingsType.PUBLIC_THEME,
                SettingsCodec.withoutDefaults(Counter.class, Counter::new), kit.documents(), kit.unitOfWork());

            assertThat(document.current().getCount()).isZero();
            assertThatThrownBy(() -> document.update(counter -> counter)).isInstanceOf(UnreadableSettingsException.class);
            assertThat(kit.storedText(type)).isEqualTo(MALFORMED);
            assertThat(kit.version(type)).isEqualTo(version);
        }
    }

    @SqlContractTest
    void aStoredJsonNullOrNonObjectIsUnreadable(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            for (String text : List.of("null", "[1,2]", "\"text\"")) {
                kit.storeText(TYPE, text);

                SettingsDocumentService.RawSettingsState read = kit.documents().getRawState(TYPE);

                assertThat(read.readable()).isFalse();
                assertThat(read.exists()).isTrue();
                assertThat(read.data()).isEmpty();
                assertThatThrownBy(() -> kit.documents().updateLatest(TYPE, UnaryOperator.identity()))
                    .isInstanceOf(UnreadableSettingsException.class);
                assertThat(kit.storedText(TYPE)).isEqualTo(text);
            }
        }
    }

    @SqlContractTest
    void aWriteFromAnUnreadableReadReplacesTheDocument(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            kit.storeText(TYPE, MALFORMED);
            long version = kit.version(TYPE);

            SettingsDocumentService.RawSettingsState written = kit.write(() ->
                kit.documents().updateFrom(TYPE, kit.documents().getRawState(TYPE), current -> Map.of(COUNT, 1)));

            assertThat(written.readable()).isTrue();
            assertThat(written.version()).isEqualTo(version + 1);
            assertThat(kit.stored(TYPE)).isEqualTo(Map.of(COUNT, 1));
        }
    }

    private static void assertExactlyOneWon(List<? extends Outcome<?>> outcomes) {
        assertThat(outcomes.stream().filter(Outcome::succeeded).count()).isEqualTo(1);
        assertThat(outcomes.stream().filter(outcome -> !outcome.succeeded()).findFirst().orElseThrow().failure())
            .isInstanceOf(StaleClientVersionException.class);
    }

    private static Map<String, Object> incremented(Map<String, Object> current) {
        current.put(COUNT, ((Number) current.getOrDefault(COUNT, 0)).intValue() + 1);
        return current;
    }

    private static SettingsDocumentService documents(InstanceTestKit kit, SettingsRepository repository) {
        return new SettingsDocumentService(repository, kit.unitOfWork(), kit.database().jsonColumns());
    }

    static final class Counter {
        private int count;

        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }
    }
}
