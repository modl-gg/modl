package gg.modl.backend.transcription.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.http.AiAddressPolicy;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.ai.http.AiScopeResolvers;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import java.net.InetAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class TranscriptionSettingsServiceTest {
    private static final String OWNER = "owner@example.com";

    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final AuditActors actors = mock(AuditActors.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aCompleteLocalConnectionBecomesReadyWithoutAKey(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "Systran/faster-whisper-small",
                List.of("en"), true));

            assertThat(service.state().readiness()).isEqualTo(Readiness.READY);
            assertThat(service.usable()).isPresent();
            assertThat(service.view().activeProvider()).isEqualTo("speaches");
        });
    }

    @SqlContractTest
    void aProviderThatTrainsOnDataNeedsTheAcknowledgementFirst(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "mistral", new TranscriptionConnectionInput(null, "ms-secret-key", "voxtral-mini-latest",
                List.of(), false));

            assertCode(() -> service.updateSettings(OWNER, new TranscriptionSettingsUpdate("mistral", null, List.of(), null)),
                SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
            assertThat(service.view().activeProvider()).isNull();

            service.updateSettings(OWNER, new TranscriptionSettingsUpdate(null, null, List.of(training("gemini")), null));
            assertCode(() -> service.updateSettings(OWNER, new TranscriptionSettingsUpdate("mistral", null, List.of(), null)),
                SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);

            service.updateSettings(OWNER, new TranscriptionSettingsUpdate("mistral", null, List.of(training("mistral")), null));

            assertThat(service.view().activeProvider()).isEqualTo("mistral");
            assertThat(service.usable()).isPresent();
            assertThat(service.view().acknowledgements().find(AcknowledgementKind.PROVIDER_TRAINING, "mistral"))
                .hasValueSatisfying(recorded -> assertThat(recorded.acknowledgedBy()).isEqualTo("Admin"));
        });
    }

    @SqlContractTest
    void aTrainingProviderIsSavedAndActivatedInOneRequest(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            assertCode(() -> service.saveConnection(OWNER, "mistral", new TranscriptionConnectionInput(null, "ms-secret-key",
                "voxtral-mini-latest", List.of(), true)), SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);

            service.saveConnection(OWNER, "mistral", new TranscriptionConnectionInput(null, "ms-secret-key", "voxtral-mini-latest",
                List.of(), true, List.of(training("mistral"))));

            assertThat(service.view().activeProvider()).isEqualTo("mistral");
            assertThat(service.usable()).isPresent();
            assertThat(service.view().acknowledgementKinds()).contains(AcknowledgementKind.PROVIDER_TRAINING);
        });
    }

    @SqlContractTest
    void anAcknowledgementThisPageDoesNotTakeIsAnInvalidArgument(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            assertCode(() -> service.updateSettings(OWNER, new TranscriptionSettingsUpdate(null, null,
                List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING, 1, "host.example")), null)), "INVALID_ARGUMENT");
            assertCode(() -> service.updateSettings(OWNER, new TranscriptionSettingsUpdate(null, null,
                List.of(new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, 1)), null)), "INVALID_ARGUMENT");
        });
    }

    @SqlContractTest
    void aTrainingAcknowledgementNamesACatalogProviderThatTrainsOnData(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            assertCode(() -> service.updateSettings(OWNER, new TranscriptionSettingsUpdate(null, null, List.of(training("openai2")), null)),
                "INVALID_ARGUMENT");
            assertCode(() -> service.updateSettings(OWNER, new TranscriptionSettingsUpdate(null, null, List.of(training("groq")), null)),
                "INVALID_ARGUMENT");
            assertThat(service.view().acknowledgements().recorded()).isEmpty();
        });
    }

    @SqlContractTest
    void anEnvironmentKeyIsNeverSentToADraftUrl(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.transcription.provider", "speaches")
            .withProperty("modl.transcription.api-key", "env-key-12345")
            .withProperty("modl.transcription.base-url", "http://10.0.0.5:8000/v1");
        run(target, environment, (kit, service) -> {
            assertThat(service.draft(new TranscriptionDraft("speaches", null, null, "tiny", List.of()), true).apiKey())
                .isEqualTo("env-key-12345");
            assertThat(service.draft(new TranscriptionDraft("speaches", "http://10.0.0.9:8000/v1", null, "tiny", List.of()), true)
                .apiKey()).isNull();
        });
    }

    @SqlContractTest
    void aConfiguredConnectionKeepsItsVerificationWithoutAStoredEntry(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.transcription.provider", "speaches")
            .withProperty("modl.transcription.model", "tiny");
        run(target, environment, (kit, service) -> {
            service.recordVerified(service.state().ready().orElseThrow(), true, Optional.of(AiResolvedScope.LOCAL));

            assertThat(service.view().connections()).singleElement()
                .satisfies(info -> assertThat(info.verifiedAt()).isNotNull());
            assertThat(service.settings().connections()).isEmpty();
            assertThat(service(kit, environment).view().connections()).singleElement()
                .satisfies(info -> assertThat(info.resolvedScope()).isEqualTo(AiResolvedScope.LOCAL));
        });
    }

    @SqlContractTest
    void onlyAConnectionChangeNotifiesTheListeners(DialectTarget target) {
        TranscriptionSettingsListener listener = mock(TranscriptionSettingsListener.class);
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Admin"));
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory.resolve("instance"))) {
            TranscriptionSettingsService service = service(kit, new MockEnvironment(), List.of(listener));
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "tiny", List.of(), true));
            service.updateSettings(OWNER, new TranscriptionSettingsUpdate(null, null, List.of(), List.of("modl")));
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, null, List.of("en"), false));

            verify(listener, times(1)).transcriptionConnectionChanged();
        }
    }

    @SqlContractTest
    void aListenerOfTheSaveAlreadySeesTheScopeOfTheNewAddress(DialectTarget target) {
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Admin"));
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory.resolve("instance"))) {
            TranscriptionSettingsStore store = new TranscriptionSettingsStore(kit.documents(), kit.unitOfWork());
            List<Optional<AiResolvedScope>> seen = new ArrayList<>();
            TranscriptionSettingsService service = service(kit, new MockEnvironment(),
                List.of(() -> seen.add(store.current().scope("speaches").map(RecordedScope::scope))),
                AiScopeResolvers.resolving(new AiConnectScopes(), InetAddress.getLoopbackAddress()));

            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "tiny", List.of(), true));

            assertThat(seen).containsExactly(Optional.of(AiResolvedScope.LOCAL));
        }
    }

    @SqlContractTest
    void changingTheBaseUrlDropsTheSavedKey(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "custom", new TranscriptionConnectionInput("http://10.0.0.5:9000/v1", "cu-secret-key", "w",
                List.of(), false));

            service.saveConnection(OWNER, "custom", new TranscriptionConnectionInput("http://10.0.0.6:9000/v1", null, null, List.of(),
                false));

            TranscriptionSettingsView.ConnectionInfo info = service.view().connections().getFirst();
            assertThat(info.baseUrl()).isEqualTo("http://10.0.0.6:9000/v1");
            assertThat(info.hasApiKey()).isFalse();
        });
    }

    @SqlContractTest
    void plainHttpIsRefusedForPublicHostsAndAcceptedForLocalOnes(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            assertCode(() -> service.saveConnection(OWNER, "custom", new TranscriptionConnectionInput("http://8.8.8.8/v1", null, "w",
                List.of(), false)), AiBaseUrlPolicy.HTTP_PUBLIC);

            service.saveConnection(OWNER, "custom", new TranscriptionConnectionInput("http://192.168.1.20:8000/v1", null, "w",
                List.of(), false));
            assertThat(service.view().connections()).singleElement()
                .satisfies(info -> assertThat(info.baseUrl()).isEqualTo("http://192.168.1.20:8000/v1"));
        });
    }

    @SqlContractTest
    void anEnvironmentKeyLocksTheProviderKeyAndUrl(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.transcription.provider", "groq")
            .withProperty("modl.transcription.api-key", "gsk-environment-key");
        run(target, environment, (kit, service) -> {
            assertThat(service.view().managed().baseUrl()).isTrue();
            assertManaged(() -> service.saveConnection(OWNER, "groq", new TranscriptionConnectionInput("https://proxy.example/v1", null,
                null, List.of(), false)));
            assertManaged(() -> service.saveConnection(OWNER, "openai", new TranscriptionConnectionInput(null, "sk-other", "whisper-1",
                List.of(), false)));

            service.saveConnection(OWNER, "groq", new TranscriptionConnectionInput(null, null, "whisper-large-v3-turbo", List.of(), false));

            TranscriptionConnection connection = service.state().ready().orElseThrow();
            assertThat(connection.apiKey()).isEqualTo("gsk-environment-key");
            assertThat(connection.baseUrl().toString()).isEqualTo("https://api.groq.com/openai/v1");
            assertThat(service.view().activeProvider()).isEqualTo("groq");
        });
    }

    @SqlContractTest
    void aSavedUrlIsIgnoredWhileTheEnvironmentOwnsTheConnection(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.transcription.provider", "speaches")
            .withProperty("modl.transcription.api-key", "env-key-12345");
        run(target, new MockEnvironment(), (kit, saving) -> {
            saving.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput("http://10.0.0.9:8000/v1", "saved-key-123", "tiny",
                List.of(), true));
            TranscriptionSettingsService service = service(kit, environment);
            TranscriptionConnection connection = service.state().ready().orElseThrow();
            assertThat(connection.baseUrl().toString()).isEqualTo("http://localhost:8000/v1");
            assertThat(connection.apiKey()).isEqualTo("env-key-12345");
        });
    }

    @SqlContractTest
    void aVerificationIsRecordedOnlyForTheConnectionThatWasTested(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "tiny", List.of(), true));
            TranscriptionConnection tested = service.state().ready().orElseThrow();
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "small", List.of(), false));

            assertThat(service.recordVerified(tested, true, Optional.empty())).isFalse();
            assertThat(service.view().connections().getFirst().verifiedAt()).isNull();

            assertThat(service.recordVerified(service.state().ready().orElseThrow(), true, Optional.empty())).isTrue();
            assertThat(service.view().connections().getFirst().verifiedAt()).isNotNull();

            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "tiny", List.of(), false));
            assertThat(service.view().connections().getFirst().verifiedAt()).isNull();
        });
    }

    @SqlContractTest
    void aConnectionThatIsNotActiveIsVerifiedWithoutBeingReportedAsTheOneInUse(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "tiny", List.of(), true));
            service.saveConnection(OWNER, "groq", new TranscriptionConnectionInput(null, "gsk-secret-value", "whisper", List.of(), false));
            TranscriptionConnection inactive = service.draft(new TranscriptionDraft("groq", null, null, "whisper", List.of()), true);

            assertThat(service.recordVerified(inactive, true, Optional.empty())).isFalse();
            assertThat(service.view().connections()).filteredOn(info -> info.verifiedAt() != null).hasSize(1);
        });
    }

    @SqlContractTest
    void aTestWithoutSpeechScoresTurnsActionsFromVoiceOffUntilOneWithScores(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "speaches", new TranscriptionConnectionInput(null, null, "tiny", List.of(), true));
            TranscriptionConnection active = service.state().ready().orElseThrow();
            TranscriptionVoiceReportReadiness readiness = new TranscriptionVoiceReportReadiness(service, mock(AiConnections.class));
            assertThat(readiness.voiceActionsSupported()).isTrue();

            service.recordVerified(active, false, Optional.empty());
            assertThat(readiness.voiceActionsSupported()).isFalse();
            assertThat(new TranscriptionVoiceReportReadiness(service(kit, new MockEnvironment()), mock(AiConnections.class))
                .voiceActionsSupported()).isFalse();

            service.recordVerified(active, true, Optional.empty());
            assertThat(readiness.voiceActionsSupported()).isTrue();
        });
    }

    @SqlContractTest
    void limitsOutsideTheirRangesAreRefused(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> assertCode(() -> service.updateSettings(OWNER,
            new TranscriptionSettingsUpdate(null, new TranscriptionLimitsWrite(0, new TranscriptionUsageLimits(0, 600, 1, 10, 5, 10),
                LiveTranscriptionLimits.DEFAULTS, TranscriptionPrices.NONE), List.of(), null)),
            TranscriptionSettingsService.LIMITS_INVALID));
    }

    @SqlContractTest
    void noViewOrLogTextCarriesTheKey(DialectTarget target) {
        run(target, new MockEnvironment(), (kit, service) -> {
            service.saveConnection(OWNER, "groq", new TranscriptionConnectionInput(null, "gsk-very-secret-value", "whisper", List.of(),
                false));

            assertThat(service.view().toString()).doesNotContain("gsk-very-secret-value");
            assertThat(service.settings().toString()).doesNotContain("gsk-very-secret-value");
            assertThat(service.state().toString()).doesNotContain("gsk-very-secret-value");
        });
    }

    private void run(DialectTarget target, MockEnvironment environment, KitConsumer test) {
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Admin"));
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory.resolve("instance"))) {
            test.accept(kit, service(kit, environment));
        }
    }

    private TranscriptionSettingsService service(InstanceTestKit kit, MockEnvironment environment) {
        return service(kit, environment, List.of());
    }

    private TranscriptionSettingsService service(InstanceTestKit kit, MockEnvironment environment,
                                                 List<TranscriptionSettingsListener> listeners) {
        return service(kit, environment, listeners, AiScopeResolvers.offline(new AiConnectScopes()));
    }

    private TranscriptionSettingsService service(InstanceTestKit kit, MockEnvironment environment,
                                                 List<TranscriptionSettingsListener> listeners, AiScopeResolver scopeResolver) {
        return new TranscriptionSettingsService(new TranscriptionSettingsStore(kit.documents(), kit.unitOfWork()),
            new TranscriptionProviderCatalog(), new AiBaseUrlPolicy(new AiAddressPolicy()), new CapabilityEnvironmentReader(environment),
            new CapabilitySettingsWrites(kit.unitOfWork(), auditor, kit.instanceContext()), actors, kit.instanceContext(),
            scopeResolver, listeners, Clock.systemUTC());
    }

    private static AcknowledgementInput training(String provider) {
        return new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, AcknowledgementKind.PROVIDER_TRAINING.textRevision(), provider);
    }

    private static void assertCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("machineCode", code);
    }

    private static void assertManaged(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("machineCode", TranscriptionSettingsService.MANAGED_BY_CONFIG);
    }

    @FunctionalInterface
    private interface KitConsumer {
        void accept(InstanceTestKit kit, TranscriptionSettingsService service);
    }
}
