package gg.modl.backend.update.compat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.update.version.ReleaseVersion;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class PluginCompatibilityTest {
    private static final String BOOT_ID = "11111111-2222-3333-4444-555555555555";

    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.1.2"), ReleaseVersion.parse("3.0.0"));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    private static final MinecraftCredential MEMBER_KEY = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "k1", "lobby");

    private final RefusedServers refused = new RefusedServers(CLOCK);
    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final PluginReports reports = new PluginReports(CLOCK);
    private final PluginTargets targets = new PluginTargets(BUILD, event -> {
    });
    private final PluginCompatibilityPolicy policy = new PluginCompatibilityPolicy(BUILD, refused, reports, targets, notice);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Probe(), new MinecraftCompatibilityController(policy))
        .setControllerAdvice(new CompatibilityRefusalAdvice(), new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
        .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new StringHttpMessageConverter(), new JacksonJsonHttpMessageConverter())
        .addInterceptors(new PluginCompatibilityInterceptor(policy, targets))
        .build();

    @ParameterizedTest
    @CsvSource({"''", "' '"})
    void aVersionThreeRouteWithoutThePluginVersionIsRefused(String version) throws Exception {
        MvcResult result = mvc.perform(version.isEmpty() ? get("/v3/minecraft/probe") : fromPlugin("/v3/minecraft/probe", version))
            .andExpect(status().isBadRequest())
            .andReturn();

        assertThat(ApiError.parseFrom(result.getResponse().getContentAsByteArray()).getCode()).isEqualTo("PLUGIN_VERSION_REQUIRED");
    }

    @ParameterizedTest
    @CsvSource({"''", "' '"})
    void theProbeWithoutThePluginVersionIsRefused(String version) throws Exception {
        mvc.perform(version.isEmpty() ? get("/v2/minecraft/compatibility") : fromPlugin("/v2/minecraft/compatibility", version))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("PLUGIN_VERSION_REQUIRED"));
    }

    @Test
    void versionOneMinecraftRoutesStayOpenWithoutThePluginVersion() throws Exception {
        mvc.perform(get("/v1/minecraft/probe")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"3.1.0", "3.1.9"})
    void theSameLineIsAllowedAndLearnsTheServerVersion(String version) throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", version))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Modl-Server-Version", "3.1.2"));
    }

    @ParameterizedTest
    @CsvSource({"3.0.9, PLUGIN_OLDER", "2.9.0, PLUGIN_OLDER", "3.2.0, SERVER_OLDER", "3.1.2-rc.1, PLUGIN_OLDER",
        "3.1.3-rc.1, SERVER_OLDER", "dev, UNKNOWN"})
    void anotherLineIsRefusedWithTheFrozenContract(String version, String compatibility) throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", version))
            .andExpect(status().isConflict())
            .andExpect(header().string("X-Modl-Compatibility", compatibility))
            .andExpect(header().string("X-Modl-Server-Version", "3.1.2"))
            .andExpect(jsonPath("$.code").value("VERSION_MISMATCH"));
    }

    @Test
    void aReleaseCandidateIsToldToRunExactlyTheSameVersion() throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.1.3-rc.1")).andExpect(status().isConflict());

        verify(notice).publish(anyString(), eq("SPIGOT"), eq("3.1.3-rc.1"), eq("3.1.2"), eq("Update this modl server to 3.1.3-rc.1."));
    }

    @Test
    void theRefusalIsJsonEvenForProtobufClients() throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.0.0").accept("application/x-protobuf"))
            .andExpect(status().isConflict())
            .andExpect(header().string("X-Modl-Compatibility", "PLUGIN_OLDER"));
    }

    @Test
    void theProbeAnswersNoContentOrTheRefusal() throws Exception {
        mvc.perform(fromPlugin("/v2/minecraft/compatibility", "3.1.0")).andExpect(status().isNoContent());
        mvc.perform(fromPlugin("/v2/minecraft/compatibility", "3.0.0")).andExpect(status().isConflict());
    }

    @Test
    void onlyMinecraftRoutesAreChecked() throws Exception {
        mvc.perform(fromPlugin("/v1/panel/probe", "2.9.0")).andExpect(status().isOk());
        mvc.perform(fromPlugin("/v1/minecraft/probe", "2.9.0")).andExpect(status().isConflict());
    }

    @Test
    void aRefusedProcessIsListedUntilItIsAccepted() throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.0.0"));
        assertThat(refused.current()).singleElement().satisfies(server -> {
            assertThat(server.bootId()).isEqualTo(BOOT_ID);
            assertThat(server.pluginVersion()).isEqualTo("3.0.0");
        });

        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.1.0"));
        assertThat(refused.current()).isEmpty();
    }

    @Test
    void versionsShownOnTheConsoleCannotCarryControlCharacters() {
        assertThat(PluginIdentity.of("3.0\n\u001b[31m", null, "SPIGOT").pluginVersion()).isEqualTo("3.0???31m");
    }

    @Test
    void refusalsStayBounded() {
        for (int index = 0; index < RefusedServers.CAPACITY + 10; index++) {
            refused.refused(PluginCaller.connecting(PluginIdentity.of("3.0.0", String.format("%08d", index), "SPIGOT"),
                MinecraftCredential.instanceKey(), ServerRole.SERVER_ROLE_CORE, null), policy.compatibilityOf("3.0.0"));
        }

        assertThat(refused.current()).hasSize(RefusedServers.CAPACITY);
    }

    @Test
    void refusedMembersNeverPushARefusedCoreOut() {
        refused.refused(PluginCaller.connecting(PluginIdentity.of("3.2.0", BOOT_ID, "VELOCITY"), MinecraftCredential.instanceKey(),
            ServerRole.SERVER_ROLE_CORE, null), policy.compatibilityOf("3.2.0"));
        for (int index = 0; index < RefusedServers.CAPACITY + 10; index++) {
            refused.refused(PluginCaller.connecting(PluginIdentity.of("3.2.0", String.format("%08d", index), "SPIGOT"),
                MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-" + index, "server-" + index),
                ServerRole.SERVER_ROLE_MEMBER, null), policy.compatibilityOf("3.2.0"));
        }

        assertThat(refused.current()).hasSize(RefusedServers.CAPACITY).first().extracting(RefusedServer::bootId).isEqualTo(BOOT_ID);
        assertThat(refused.current()).last().extracting(RefusedServer::keyName).isEqualTo("server-" + (RefusedServers.CAPACITY + 9));
    }

    private static MockHttpServletRequestBuilder fromPlugin(String path, String version) {
        return calling(get(path), version, MinecraftCredential.instanceKey());
    }

    private static MockHttpServletRequestBuilder startingAs(String role, String version, MinecraftCredential credential) {
        return calling(post("/v2/minecraft/startup"), version, credential).header("X-Modl-Server-Role", role);
    }

    private static MockHttpServletRequestBuilder calling(MockHttpServletRequestBuilder request, String version,
                                                         MinecraftCredential credential) {
        return request
            .requestAttr(RequestAttribute.MINECRAFT_CREDENTIAL, credential)
            .header("X-Modl-Plugin-Version", version)
            .header("X-Modl-Boot-Id", BOOT_ID)
            .header("X-Modl-Platform", "SPIGOT");
    }

    @Test
    void everyMinecraftAnswerNamesTheVersionToRunRefusalsIncluded() throws Exception {
        targets.publish(new PluginUpdateTarget(ReleaseVersion.parse("3.2.0"), false, 7));
        String target = "version=3.2.0;install=false;attempt=7";

        for (String version : List.of("3.1.0", "3.0.0", "3.2.0")) {
            assertThat(mvc.perform(fromPlugin("/v3/minecraft/probe", version)).andReturn().getResponse().getHeaders("X-Modl-Plugin-Target"))
                .containsExactly(target);
        }
        mvc.perform(get("/v3/minecraft/probe")).andExpect(status().isBadRequest())
            .andExpect(header().string("X-Modl-Plugin-Target", target));
        mvc.perform(get("/v1/panel/probe")).andExpect(header().doesNotExist("X-Modl-Plugin-Target"));
    }

    @Test
    void aRefusedServerKeepsItsRoleItsKeyAndItsReport() throws Exception {
        mvc.perform(startingAs("CORE", "3.0.0", MinecraftCredential.instanceKey())
            .header("X-Modl-Plugin-Update", "status=DOWNLOADING;version=3.1.2")).andExpect(status().isConflict());
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.0.0")).andExpect(status().isConflict());

        assertThat(refused.current()).singleElement().satisfies(server -> {
            assertThat(server.role()).isEqualTo(ServerRole.SERVER_ROLE_CORE);
            assertThat(server.keyName()).isNull();
            assertThat(server.update()).isEqualTo(PluginUpdateReport.of(PluginUpdateStatus.DOWNLOADING, ReleaseVersion.parse("3.1.2")));
        });
    }

    @Test
    void aKeyForServersBehindAProxyIsNeverRecordedAsACore() throws Exception {
        mvc.perform(startingAs("CORE", "3.2.0", MEMBER_KEY)).andExpect(status().isConflict());

        assertThat(refused.current()).singleElement().satisfies(server -> {
            assertThat(server.role()).isEqualTo(ServerRole.SERVER_ROLE_MEMBER);
            assertThat(server.keyName()).isEqualTo("lobby");
        });
    }

    @Test
    void aKeyForServersBehindAProxyIsAMemberInEveryCall() throws Exception {
        mvc.perform(calling(get("/v3/minecraft/probe"), "3.2.0", MEMBER_KEY)).andExpect(status().isConflict());

        assertThat(refused.current()).singleElement().extracting(RefusedServer::role).isEqualTo(ServerRole.SERVER_ROLE_MEMBER);
    }

    @Test
    void aCallThatNamesNoKnownRoleIsRecordedWithoutOne() throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.2.0")).andExpect(status().isConflict());
        assertThat(refused.current()).singleElement().extracting(RefusedServer::role).isEqualTo(ServerRole.SERVER_ROLE_UNSPECIFIED);

        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.2.0").header("X-Modl-Server-Role", "OBSERVER")).andExpect(status().isConflict());
        assertThat(refused.current()).singleElement().extracting(RefusedServer::role).isEqualTo(ServerRole.SERVER_ROLE_UNSPECIFIED);
    }

    @Test
    void aServerKeyCannotReplaceTheEntryOfAnotherServer() throws Exception {
        mvc.perform(startingAs("CORE", "3.2.0", MinecraftCredential.instanceKey()));
        mvc.perform(startingAs("MEMBER", "3.0.0", MEMBER_KEY));
        mvc.perform(calling(get("/v3/minecraft/probe"), "3.1.0", MEMBER_KEY)).andExpect(status().isOk());

        assertThat(refused.current()).singleElement().extracting(RefusedServer::role, RefusedServer::pluginVersion)
            .containsExactly(ServerRole.SERVER_ROLE_CORE, "3.2.0");
    }

    @Test
    void anAcceptedServersReportIsKeptOnlyForAFullKey() throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.1.0").header("X-Modl-Plugin-Update", "status=READY;version=3.2.0"));
        assertThat(reports.of(MinecraftCredential.instanceKey(), BOOT_ID)).contains(PluginUpdateReport.of(PluginUpdateStatus.READY, ReleaseVersion.parse("3.2.0")));

        mvc.perform(calling(get("/v3/minecraft/probe"), "3.1.0", MEMBER_KEY).header("X-Modl-Plugin-Update", "status=FAILED;version=3.2.0"));
        assertThat(reports.of(MinecraftCredential.instanceKey(), BOOT_ID)).map(PluginUpdateReport::status).contains(PluginUpdateStatus.READY);
    }

    @Test
    void theRefusalOnTheConsoleSaysWhatHappensNext() throws Exception {
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.0.0"));
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.0.1").header("X-Modl-Plugin-Update",
            "status=BLOCKED;version=3.1.2;problem=TURNED_OFF"));
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.0.0-rc.1"));
        targets.publish(new PluginUpdateTarget(ReleaseVersion.parse("3.2.0"), true, 1));
        mvc.perform(fromPlugin("/v3/minecraft/probe", "3.2.0"));

        verify(notice).publish(anyString(), eq("SPIGOT"), eq("3.0.0"), eq("3.1.2"),
            eq("It downloads modl 3.1.2 by itself; restart it when it is ready."));
        verify(notice).publish(anyString(), eq("SPIGOT"), eq("3.0.1"), eq("3.1.2"), eq("Update the plugin on that server to 3.1.x."));
        verify(notice).publish(anyString(), eq("SPIGOT"), eq("3.0.0-rc.1"), eq("3.1.2"), eq("Update the plugin on that server to 3.1.x."));
        verify(notice).publish(anyString(), eq("SPIGOT"), eq("3.2.0"), eq("3.1.2"),
            eq("It connects once this modl server runs 3.2.0 too."));
    }

    @RestController
    static final class Probe {
        @GetMapping("/v3/minecraft/probe")
        String probe() {
            return "ok";
        }

        @GetMapping("/v1/minecraft/probe")
        String versionOneProbe() {
            return "ok";
        }

        @PostMapping("/v2/minecraft/startup")
        String startup() {
            return "ok";
        }

        @GetMapping("/v1/panel/probe")
        String panelProbe() {
            return "ok";
        }
    }
}
