package gg.modl.backend.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.http.AiAddressPolicy;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiProviderCallFactory;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.screening.probe.ScreeningProbeResult;
import gg.modl.backend.screening.probe.ScreeningProbeService;
import gg.modl.backend.screening.protocol.ScreeningCall;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningConnectionInput;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningSettingsStore;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class ScreeningSettingsServiceTest {
    private static final String OWNER = "owner@example.com";

    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final AuditActors actors = mock(AuditActors.class);
    private final AiConnectScopes scopes = new AiConnectScopes();

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theModerationApiUsesTheFixedEndpointAndItsModel(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.MODERATION_API, "sk-moderation-key", null, null, null));

            ScreeningConnection connection = service.state().ready().orElseThrow();
            assertThat(connection.baseUrl()).isEqualTo(ScreeningCatalog.MODERATION_BASE_URL);
            assertThat(connection.model()).isEqualTo(ScreeningCatalog.MODERATION_MODEL);
            assertThat(service.view().hasModerationApiKey()).isTrue();
            assertThat(service.view().toString()).doesNotContain("sk-moderation-key");
        });
    }

    @SqlContractTest
    void aGuardModelNeedsAUrlAndAModelButNoKey(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            assertCode(() -> service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null,
                "http://10.0.0.5:11434/v1", null, null)), ScreeningSettingsService.NOT_READY);

            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.5:11434/v1", null,
                "llama-guard3:1b"));

            assertThat(service.state().readiness()).isEqualTo(Readiness.READY);
        });
    }

    @SqlContractTest
    void changingTheGuardUrlDropsItsKey(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.5:8000/v1",
                "guard-key-123", "guard"));

            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.6:8000/v1", null,
                null));

            assertThat(service.view().hasGuardKey()).isFalse();
            assertThat(service.view().guardBaseUrl()).isEqualTo("http://10.0.0.6:8000/v1");
        });
    }

    @SqlContractTest
    void plainHttpToAPublicGuardIsRefused(DialectTarget target) {
        run(target, new MockEnvironment(), service -> assertCode(() -> service.saveConnection(OWNER,
            new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://8.8.8.8/v1", null, "guard")), AiBaseUrlPolicy.HTTP_PUBLIC));
    }

    @SqlContractTest
    void theEnvironmentLocksTheConnection(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.screening.kind", "moderation-api")
            .withProperty("modl.screening.api-key", "sk-env-moderation");
        run(target, environment, service -> {
            assertThat(service.state().ready()).hasValueSatisfying(connection -> {
                assertThat(connection.kind()).isEqualTo(ScreeningKind.MODERATION_API);
                assertThat(connection.apiKey()).isEqualTo("sk-env-moderation");
            });
            assertThatThrownBy(() -> service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.NONE, null, null, null, null)))
                .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("machineCode", ScreeningSettingsService.MANAGED_BY_CONFIG);
        });
    }

    @SqlContractTest
    void onlyThePublicScreeningAcknowledgementIsAccepted(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            assertCode(() -> service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.VOICE_EVIDENCE, 1))),
                SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);

            service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
                AcknowledgementKind.PUBLIC_SCREENING.textRevision())));

            assertThat(service.view().acknowledgements().holds(AcknowledgementKind.PUBLIC_SCREENING)).isTrue();
        });
    }

    @SqlContractTest
    void aSuccessfulProbeMarksTheConnectionVerified(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            try (LocalAiServer server = LocalAiServer.start()) {
                server.json("/v1/chat/completions", 200, "{\"choices\":[{\"message\":{\"content\":\"safe\"}}]}");
                service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, server.baseUrl() + "/v1", null,
                    "guard"));
                ScreeningProbeService probe = new ScreeningProbeService(service, new ScreeningCall(AiProviderCallFactory.local(scopes)),
                    scopes);

                ScreeningProbeResult result = probe.test(service.state().ready().orElseThrow());

                assertThat(result.success()).isTrue();
                assertThat(service.view().verifiedAt()).isNotNull();
            }
        });
    }

    @Test
    void theModerationProbeNeedsCategoryScores() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/moderations", 200, "{\"results\":[{\"flagged\":false}]}");
            ScreeningConnection connection = new ScreeningConnection(ScreeningKind.MODERATION_API,
                URI.create(server.baseUrl() + "/v1"), "sk", ScreeningCatalog.MODERATION_MODEL);
            ScreeningProbeService probe = new ScreeningProbeService(mock(ScreeningSettingsService.class),
                new ScreeningCall(AiProviderCallFactory.local(scopes)), scopes);

            ScreeningProbeResult result = probe.test(connection);

            assertThat(result.success()).isFalse();
            assertThat(result.failure()).isEqualTo(AiFailureKind.INVALID_RESPONSE);
            assertThat(server.requests().getFirst().body()).contains("omni-moderation-latest");
        }
    }

    private void run(DialectTarget target, MockEnvironment environment, ServiceConsumer test) {
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Admin"));
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory.resolve("instance"))) {
            test.accept(new ScreeningSettingsService(new ScreeningSettingsStore(kit.documents(), kit.unitOfWork()),
                new AiBaseUrlPolicy(new AiAddressPolicy()), new CapabilityEnvironmentReader(environment), kit.unitOfWork(), auditor, actors,
                kit.instanceContext(), scopes, List.of(), Clock.systemUTC()));
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void assertCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("machineCode", code);
    }

    @FunctionalInterface
    private interface ServiceConsumer {
        void accept(ScreeningSettingsService service) throws Exception;
    }
}
