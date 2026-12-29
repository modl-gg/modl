package gg.modl.backend.update.compat;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.update.version.CompatibilityHeaders;
import org.springframework.http.HttpStatus;

public class PluginVersionRequiredException extends BaseApplicationException {
    private static final String MESSAGE = "Plugin requests must name the plugin version in " + CompatibilityHeaders.PLUGIN_VERSION;

    public PluginVersionRequiredException() {
        super(MESSAGE, HttpStatus.valueOf(CompatibilityHeaders.REQUIRED_STATUS), CompatibilityHeaders.PLUGIN_VERSION_REQUIRED_CODE);
    }
}
