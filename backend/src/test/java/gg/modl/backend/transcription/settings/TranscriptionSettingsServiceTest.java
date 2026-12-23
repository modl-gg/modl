package gg.modl.backend.transcription.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.http.AiAddressPolicy;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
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
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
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

            service.updateSettings(OWNER, new TranscriptionSettingsUpdate("mistral", null,
                List.of(new AcknowledgementInput(AcknowledgementKind.PROVIDER_TRAINING, AcknowledgementKind.PROVIDER_TRAINING.textRevision())),
                null));

            assertThat(service.view().activeProvider()).isEqualTo("mistral");
            assertThat(service.usable()).isPresent();
            assertThat(service.view().acknowledgements().find(AcknowledgementKind.PROVIDER_TRAINING))
                .hasValueSatisfying(recorded -> assertThat(recorded.acknowledgedBy()).isEqualTo("Admin"));
        });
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

            service.recordVerified(tested, AiResolvedScope.LOCAL);
            assertThat(service.view().connections().getFirst().verifiedAt()).isNull();

            service.recordVerified(service.state().ready().orElseThrow(), AiResolvedScope.LOCAL);
            assertThat(service.view().connections().getFirst().verifiedAt()).isNotNull();
            assertThat(service.view().connections().getFirst().resolvedScope()).isEqualTo(AiResolvedScope.LOCAL);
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
        return new TranscriptionSettingsService(new TranscriptionSettingsStore(kit.documents(), kit.unitOfWork()),
            new TranscriptionProviderCatalog(), new AiBaseUrlPolicy(new AiAddressPolicy()), new CapabilityEnvironmentReader(environment),
            kit.unitOfWork(), auditor, actors, kit.instanceContext(), new AiConnectScopes(), List.of(), Clock.systemUTC());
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
