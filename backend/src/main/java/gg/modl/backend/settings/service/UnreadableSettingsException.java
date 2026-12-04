package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ConflictException;

public class UnreadableSettingsException extends ConflictException {
    public static final String CODE = "SETTINGS_UNREADABLE";

    public UnreadableSettingsException(String settingsName) {
        super("The stored " + settingsName + " settings cannot be read by this version of modl", CODE);
    }
}
