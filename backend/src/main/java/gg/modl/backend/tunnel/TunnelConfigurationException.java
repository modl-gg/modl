package gg.modl.backend.tunnel;

import gg.modl.backend.infrastructure.startup.StartRefusedException;

public class TunnelConfigurationException extends StartRefusedException {
    public TunnelConfigurationException(String message) {
        super(message);
    }
}
