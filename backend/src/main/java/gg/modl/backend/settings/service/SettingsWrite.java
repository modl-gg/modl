package gg.modl.backend.settings.service;

public record SettingsWrite<T>(T before, VersionedSettings<T> after) {
}
