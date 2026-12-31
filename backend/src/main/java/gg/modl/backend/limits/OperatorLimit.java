package gg.modl.backend.limits;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public enum OperatorLimit {
    MAX_UPLOAD_MB("maxUploadMb", "MODL_MAX_UPLOAD_MB", "Maximum upload size (MB)", 100, 1, 10_240),
    MAX_STORAGE_GB("maxStorageGb", "MODL_MAX_STORAGE_GB", "Total upload storage (GB, 0 = no limit)", 0, 0, 1_000_000),
    MAX_VISITOR_GB("maxVisitorGb", "MODL_MAX_VISITOR_GB", "Files from visitors (GB, 0 = no limit)", 10, 0, 1_000_000),
    BACKUP_KEEP("backupKeep", "MODL_BACKUP_KEEP", "Nightly backups kept", 7, 1, 365),
    BACKUP_HOUR("backupHour", "MODL_BACKUP_HOUR", "Nightly backup hour", 4, 0, 23),
    IP_HISTORY_DAYS("ipHistoryDays", "MODL_IP_HISTORY_DAYS", "IP history retention (days)", 365, 1, 3650),
    NOTIFICATION_DAYS("notificationDays", "MODL_NOTIFICATION_EXPIRY_DAYS", "Player notification retention (days)", 90, 1, 3650);

    public static final Set<OperatorLimit> ALL = Collections.unmodifiableSet(EnumSet.allOf(OperatorLimit.class));
    public static final Set<OperatorLimit> UPLOADS =
        Collections.unmodifiableSet(EnumSet.of(MAX_UPLOAD_MB, MAX_STORAGE_GB, MAX_VISITOR_GB));

    private final String documentKey;
    private final String environmentVariable;
    private final String label;
    private final int defaultValue;
    private final int min;
    private final int max;

    OperatorLimit(String documentKey, String environmentVariable, String label, int defaultValue, int min, int max) {
        this.documentKey = documentKey;
        this.environmentVariable = environmentVariable;
        this.label = label;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
    }

    public String documentKey() {
        return documentKey;
    }

    public String environmentVariable() {
        return environmentVariable;
    }

    public String label() {
        return label;
    }

    public int defaultValue() {
        return defaultValue;
    }

    public int min() {
        return min;
    }

    public int max() {
        return max;
    }

    public boolean admits(int value) {
        return value >= min && value <= max;
    }

    public String rangeDescription() {
        return label + " must be between " + min + " and " + max;
    }
}
