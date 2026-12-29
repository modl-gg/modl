package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.HttpUrl;
import gg.modl.minecraft.core.connection.config.ConnectionYaml;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.update.release.ReleaseLayout;
import gg.modl.update.version.ReleaseVersion;

import java.util.Map;

public final class ReleaseSource {
    static final String DEFAULT_BASE_URL = PluginInfo.URL + "/releases";

    private final ReleaseLayout layout;
    private final String host;

    private ReleaseSource(ReleaseLayout layout, String host) {
        this.layout = layout;
        this.host = host;
    }

    public static ReleaseSource of(Map<String, String> forwardedSwitches) {
        String configured = forwardedSwitches.get(ForwardedSwitches.BASE_URL);
        String baseUrl = configured == null ? DEFAULT_BASE_URL : configured;
        try {
            return new ReleaseSource(new ReleaseLayout(baseUrl), HttpUrl.parseBase(baseUrl).getAddress().getHost());
        } catch (IllegalArgumentException invalid) {
            throw EmbeddedServerException.host("The modl release address '" + baseUrl + "' " + invalid.getMessage() + ". Fix "
                    + ConnectionYaml.EMBEDDED_DOWNLOAD_URL + " or " + ForwardedSwitches.BASE_URL + ".", invalid);
        }
    }

    public String fileUrl(ReleaseVersion version, String file) {
        return layout.file(version, file);
    }

    String host() {
        return host;
    }
}
