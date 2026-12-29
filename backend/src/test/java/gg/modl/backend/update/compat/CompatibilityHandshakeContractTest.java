package gg.modl.backend.update.compat;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.realtime.auth.RealtimeAuthenticationException;
import gg.modl.proto.modl.v1.ErrorCode;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.update.SurfaceFixtures;
import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.VersionCompatibility;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CompatibilityHandshakeContractTest {
    @Test
    void theBackendReadsTheFrozenHandshake() {
        assertThat(SurfaceFixtures.compatibilityHandshake())
            .isEqualTo(SurfaceFixtures.lines(SurfaceFixtures.COMPATIBILITY_HANDSHAKE))
            .contains("request-header plugin-version X-Modl-Plugin-Version",
                "request-header boot-id X-Modl-Boot-Id max 36",
                "request-header platform X-Modl-Platform max 16",
                "refusal 409 VERSION_MISMATCH",
                "missing-version 400 PLUGIN_VERSION_REQUIRED",
                "realtime-close version-mismatch 4014");
    }

    @Test
    void pluginIdentityReadsTheFrozenHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Modl-Plugin-Version", "3.1.0");
        headers.put("X-Modl-Boot-Id", "11111111-2222-3333-4444-555555555555");
        headers.put("X-Modl-Platform", "velocity");

        PluginIdentity identity = PluginIdentity.fromHeaders(headers::get);

        assertThat(identity).isEqualTo(new PluginIdentity("3.1.0", "11111111-2222-3333-4444-555555555555", "VELOCITY"));
    }

    @Test
    void aMissingOrBlankVersionIsNoIdentity() {
        assertThat(PluginIdentity.fromHeaders(name -> null)).isNull();
        assertThat(PluginIdentity.fromHeaders(name -> name.equals("X-Modl-Plugin-Version") ? " " : null)).isNull();
    }

    @Test
    void theRefusalAndTheMissingVersionCarryTheFrozenStatusAndCode() {
        VersionMismatchException refusal = new VersionMismatchException(VersionCompatibility.PLUGIN_OLDER, "3.1.2");
        PluginVersionRequiredException missing = new PluginVersionRequiredException();

        assertThat(refusal.getStatus().value()).isEqualTo(409);
        assertThat(refusal.getMachineCode()).isEqualTo("VERSION_MISMATCH");
        assertThat(missing.getStatus().value()).isEqualTo(400);
        assertThat(missing.getMachineCode()).isEqualTo("PLUGIN_VERSION_REQUIRED");
    }

    @Test
    void theRealtimeCloseCodesMatchTheFrozenHandshake() {
        RealtimeAuthenticationException mismatch = RealtimeAuthenticationException.versionMismatch("refused", "3.1.2");
        RealtimeAuthenticationException missing = RealtimeAuthenticationException.pluginVersionRequired();

        assertThat(RealtimeCloseCode.REALTIME_CLOSE_CODE_VERSION_MISMATCH.getNumber())
            .isEqualTo(CompatibilityHeaders.VERSION_MISMATCH_CLOSE_CODE)
            .isEqualTo(4014);
        assertThat(mismatch.closeCode()).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_VERSION_MISMATCH);
        assertThat(missing.closeCode()).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_UNSUPPORTED_PROTOCOL);
        assertThat(missing.getErrorCode()).isEqualTo(ErrorCode.ERROR_CODE_UNSUPPORTED_PROTOCOL);
        assertThat(missing.userMessage()).contains("PLUGIN_VERSION_REQUIRED");
    }
}
