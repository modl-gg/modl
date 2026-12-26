package gg.modl.backend.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.http.AiAddressPolicy;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiProviderCallFactory;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.ai.http.AiScopeResolvers;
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
import gg.modl.backend.screening.settings.ScreeningLimitsWrite;
import gg.modl.backend.screening.settings.ScreeningSettingsListener;
import gg.modl.backend.screening.settings.ScreenUsageLimits;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningSettingsStore;
import gg.modl.backend.screening.usage.ScreeningUsage;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class ScreeningSettingsServiceTest {
    private static final String OWNER = "owner@example.com";
    private static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";
    private static final String PROBE_SCORES = """
        {"choices":[{"message":{"content":"{\\"results\\":[{\\"id\\":\\"probe\\",\\"scores\\":{\\"violence\\":0.1}}]}"}}]}""";

    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final AuditActors actors = mock(AuditActors.class);
    private final AiConnectScopes scopes = new AiConnectScopes();

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theModerationApiUsesTheFixedEndpointAndItsModel(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.MODERATION_API, "sk-moderation-key", null, null, null), List.of());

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
                "http://10.0.0.5:11434/v1", null, null), List.of()), ScreeningSettingsService.NOT_READY);

            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.5:11434/v1", null,
                "llama-guard3:1b"), List.of());

            assertThat(service.state().readiness()).isEqualTo(Readiness.READY);
        });
    }

    @SqlContractTest
    void changingTheGuardUrlDropsItsKey(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.5:8000/v1",
                "guard-key-123", "guard"), List.of());

            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.6:8000/v1", null,
                null), List.of());

            assertThat(service.view().hasGuardKey()).isFalse();
            assertThat(service.view().guardBaseUrl()).isEqualTo("http://10.0.0.6:8000/v1");
        });
    }

    @SqlContractTest
    void plainHttpToAPublicGuardIsRefused(DialectTarget target) {
        run(target, new MockEnvironment(), service -> assertCode(() -> service.saveConnection(OWNER,
            new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://8.8.8.8/v1", null, "guard"), List.of()), AiBaseUrlPolicy.HTTP_PUBLIC));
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
            assertThatThrownBy(() -> service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.NONE, null, null, null, null), List.of()))
                .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("machineCode", ScreeningSettingsService.MANAGED_BY_CONFIG);
        });
    }

    @SqlContractTest
    void anEnvironmentKindInAnotherSpellingStillManagesTheConnection(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.screening.kind", "MODERATION_API")
            .withProperty("modl.screening.api-key", "sk-env-moderation");
        run(target, environment, service -> assertThat(service.state().ready())
            .hasValueSatisfying(connection -> assertThat(connection.apiKey()).isEqualTo("sk-env-moderation")));
    }

    @SqlContractTest
    void onlyThePublicScreeningAcknowledgementOfTheGuardHostIsAccepted(DialectTarget target) {
        int revision = AcknowledgementKind.PUBLIC_SCREENING.textRevision();
        run(target, new MockEnvironment(), service -> {
            assertCode(() -> service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.VOICE_EVIDENCE, 1))),
                INVALID_ARGUMENT);
            assertCode(() -> service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
                revision))), INVALID_ARGUMENT);
            assertCode(() -> service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
                revision, "guard.example"))), INVALID_ARGUMENT);
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "https://Guard.example/v1", null,
                "guard"), List.of());
            assertCode(() -> service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
                revision - 1, "guard.example"))), SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
            assertCode(() -> service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
                revision, "other.example"))), INVALID_ARGUMENT);

            service.updateSettings(OWNER, null, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING, revision,
                ScreeningSettingsService.screenedHost(URI.create("https://Guard.example/v1")))));

            assertThat(service.view().acknowledgements().holds(AcknowledgementKind.PUBLIC_SCREENING, "guard.example")).isTrue();
            assertThat(service.view().acknowledgements().holds(AcknowledgementKind.PUBLIC_SCREENING, "other.example")).isFalse();
            assertThat(service.view().acknowledgementKinds()).containsExactly(AcknowledgementKind.PUBLIC_SCREENING);
        });
    }

    @SqlContractTest
    void theAcknowledgementIsSavedWithTheConnectionItNames(DialectTarget target) {
        int revision = AcknowledgementKind.PUBLIC_SCREENING.textRevision();
        run(target, new MockEnvironment(), service -> {
            ScreeningConnectionInput guard = new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "https://Guard.example/v1", null,
                "guard");
            assertCode(() -> service.saveConnection(OWNER, guard, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
                revision, "other.example"))), INVALID_ARGUMENT);
            assertThat(service.state().ready()).isEmpty();

            service.saveConnection(OWNER, guard, List.of(new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING, revision,
                "guard.example")));

            assertThat(service.state().ready()).isPresent();
            assertThat(service.view().acknowledgements().holds(AcknowledgementKind.PUBLIC_SCREENING, "guard.example")).isTrue();
        });
    }

    @SqlContractTest
    void anEnvironmentGuardKeyIsNeverSentToADraftUrl(DialectTarget target) {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.screening.kind", "guard-model")
            .withProperty("modl.screening.api-key", "env-guard-key")
            .withProperty("modl.screening.base-url", "http://10.0.0.5:8000/v1")
            .withProperty("modl.screening.model", "guard");
        run(target, environment, service -> {
            assertThat(service.draft(new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, null, null, null), true).apiKey())
                .isEqualTo("env-guard-key");
            assertThat(service.draft(new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.9:8000/v1", null, null),
                true).apiKey()).isNull();
        });
    }

    @SqlContractTest
    void onlyAConnectionChangeNotifiesTheListeners(DialectTarget target) {
        ScreeningSettingsListener listener = mock(ScreeningSettingsListener.class);
        run(target, new MockEnvironment(), List.of(listener), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://10.0.0.5:8000/v1", null,
                "guard"), List.of());
            service.updateSettings(OWNER, new ScreeningLimitsWrite(0, new ScreenUsageLimits(10, 1000, 1)), List.of());

            verify(listener, times(1)).screeningConnectionChanged();
        });
    }

    @SqlContractTest
    void theListenersFindTheScopeOfTheSavedGuard(DialectTarget target) {
        ScreeningConnectionInput guard = new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://guard.internal:8000/v1", null,
            "guard");
        List<AiResolvedScope> recorded = new ArrayList<>();
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory.resolve("instance"))) {
            ScreeningSettingsStore store = new ScreeningSettingsStore(kit.documents(), kit.unitOfWork());
            ScreeningSettingsListener listener = () -> store.current().scope(ScreeningCatalog.GUARD_MODEL.id())
                .map(RecordedScope::scope).ifPresent(recorded::add);

            service(kit, store, new MockEnvironment(), AiScopeResolvers.resolving(scopes, InetAddress.getLoopbackAddress()),
                List.of(listener)).saveConnection(OWNER, guard, List.of());
        }

        assertThat(recorded).containsExactly(AiResolvedScope.LOCAL);
    }

    @SqlContractTest
    void savingAGuardAgainOnceItsScopeIsKnownNotifiesTheListeners(DialectTarget target) {
        ScreeningConnectionInput guard = new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "http://guard.internal:8000/v1", null,
            "guard");
        ScreeningSettingsListener listener = mock(ScreeningSettingsListener.class);
        run(target, new MockEnvironment(), List.of(listener), service -> {
            service.saveConnection(OWNER, guard, List.of());
            service.saveConnection(OWNER, guard, List.of());
            verify(listener, times(1)).screeningConnectionChanged();

            scopes.record(URI.create("http://guard.internal:8000/v1"), AiResolvedScope.LOCAL);
            service.saveConnection(OWNER, guard, List.of());
            verify(listener, times(2)).screeningConnectionChanged();
        });
    }

    @SqlContractTest
    void acknowledgingTheHostOfASavedPublicGuardNotifiesTheListeners(DialectTarget target) {
        ScreeningSettingsListener listener = mock(ScreeningSettingsListener.class);
        AcknowledgementInput acknowledgement = new AcknowledgementInput(AcknowledgementKind.PUBLIC_SCREENING,
            AcknowledgementKind.PUBLIC_SCREENING.textRevision(), "guard.example");
        run(target, new MockEnvironment(), List.of(listener), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, "https://guard.example/v1", null,
                "guard"), List.of());
            verify(listener, times(1)).screeningConnectionChanged();

            service.updateSettings(OWNER, null, List.of(acknowledgement));
            verify(listener, times(2)).screeningConnectionChanged();

            service.updateSettings(OWNER, new ScreeningLimitsWrite(0, new ScreenUsageLimits(10, 1000, 1)), List.of(acknowledgement));
            verify(listener, times(2)).screeningConnectionChanged();
        });
    }

    @Test
    void aGuardThatAnswersInProseFailsTheProbeAndIsNotRecordedAsVerified() throws Exception {
        ScreeningSettingsService settings = mock(ScreeningSettingsService.class);
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/chat/completions", 200, "{\"choices\":[{\"message\":{\"content\":\"safe\"}}]}");
            ScreeningProbeService probe = new ScreeningProbeService(settings, new ScreeningCall(AiProviderCallFactory.local(scopes)),
                mock(ScreeningUsage.class), scopes);

            ScreeningProbeResult result = probe.test(new ScreeningConnection(ScreeningKind.GUARD_MODEL,
                URI.create(server.baseUrl() + "/v1"), null, "guard"));

            assertThat(result.success()).isFalse();
            assertThat(result.failure()).isEqualTo(AiFailureKind.INVALID_RESPONSE);
            verify(settings, never()).recordVerified(any(), any());
        }
    }

    @SqlContractTest
    void aSuccessfulProbeMarksTheConnectionVerified(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            try (LocalAiServer server = LocalAiServer.start()) {
                server.json("/v1/chat/completions", 200, PROBE_SCORES);
                service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, server.baseUrl() + "/v1", null,
                    "guard"), List.of());
                ScreeningProbeService probe = new ScreeningProbeService(service, new ScreeningCall(AiProviderCallFactory.local(scopes)),
                    mock(ScreeningUsage.class), scopes);

                ScreeningProbeResult result = probe.test(service.state().ready().orElseThrow());

                assertThat(result.success()).isTrue();
                assertThat(service.view().verifiedAt()).isNotNull();

                service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null, null, null, "guard-2"), List.of());

                assertThat(service.view().verifiedAt()).isNull();
            }
        });
    }

    @SqlContractTest
    void onlyATestOfTheActiveConnectionCountsAsVerified(DialectTarget target) {
        run(target, new MockEnvironment(), service -> {
            service.saveConnection(OWNER, new ScreeningConnectionInput(ScreeningKind.MODERATION_API, "sk-moderation-key", null, null, null), List.of());
            ScreeningConnection active = service.state().ready().orElseThrow();
            ScreeningConnection draft = service.draft(new ScreeningConnectionInput(ScreeningKind.MODERATION_API, "sk-another-key", null, null,
                null), true);
            ScreeningConnection inactive = service.draft(new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null,
                "http://10.0.0.5:11434/v1", null, "guard"), true);

            assertThat(service.recordVerified(draft, Optional.empty())).isFalse();
            assertThat(service.recordVerified(inactive, Optional.empty())).isFalse();
            assertThat(service.view().verifiedAt()).isNull();
            assertThat(service.recordVerified(active, Optional.empty())).isTrue();
            assertThat(service.recordVerified(active, Optional.empty())).isTrue();
            assertThat(service.view().verifiedAt()).isNotNull();
        });
    }

    @Test
    void theModerationProbeNeedsCategoryScores() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/moderations", 200, "{\"results\":[{\"flagged\":false}]}");
            ScreeningConnection connection = new ScreeningConnection(ScreeningKind.MODERATION_API,
                URI.create(server.baseUrl() + "/v1"), "sk", ScreeningCatalog.MODERATION_MODEL);
            ScreeningProbeService probe = new ScreeningProbeService(mock(ScreeningSettingsService.class),
                new ScreeningCall(AiProviderCallFactory.local(scopes)), mock(ScreeningUsage.class), scopes);

            ScreeningProbeResult result = probe.test(connection);

            assertThat(result.success()).isFalse();
            assertThat(result.failure()).isEqualTo(AiFailureKind.INVALID_RESPONSE);
            assertThat(server.requests().getFirst().body()).contains("omni-moderation-latest");
        }
    }

    private void run(DialectTarget target, MockEnvironment environment, ServiceConsumer test) {
        run(target, environment, List.of(), test);
    }

    private void run(DialectTarget target, MockEnvironment environment, List<ScreeningSettingsListener> listeners,
                     ServiceConsumer test) {
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Admin"));
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory.resolve("instance"))) {
            test.accept(service(kit, new ScreeningSettingsStore(kit.documents(), kit.unitOfWork()), environment,
                AiScopeResolvers.offline(scopes), listeners));
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private ScreeningSettingsService service(InstanceTestKit kit, ScreeningSettingsStore store, MockEnvironment environment,
                                             AiScopeResolver resolver, List<ScreeningSettingsListener> listeners) {
        return new ScreeningSettingsService(store, new ScreeningCatalog(), new AiBaseUrlPolicy(new AiAddressPolicy()),
            new CapabilityEnvironmentReader(environment), new CapabilitySettingsWrites(kit.unitOfWork(), auditor, kit.instanceContext()),
            actors, kit.instanceContext(), resolver, listeners, Clock.systemUTC());
    }

    private static void assertCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("machineCode", code);
    }

    @FunctionalInterface
    private interface ServiceConsumer {
        void accept(ScreeningSettingsService service) throws Exception;
    }
}
