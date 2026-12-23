package gg.modl.backend.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;

public final class SettingsFailures {
    public static final String SETTINGS_FIELD_OUTSIDE_GROUP = "SETTINGS_FIELD_OUTSIDE_GROUP";
    public static final String ACKNOWLEDGEMENT_REQUIRED = "ACKNOWLEDGEMENT_REQUIRED";

    private SettingsFailures() {
    }

    public static ValidationException fieldOutsideGroup(String field) {
        return new ValidationException(field + " is not changed here", SETTINGS_FIELD_OUTSIDE_GROUP);
    }

    public static ValidationException acknowledgementRequired(String kind) {
        return new ValidationException("This change needs the " + kind + " acknowledgement", ACKNOWLEDGEMENT_REQUIRED);
    }
}
