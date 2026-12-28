package gg.modl.backend.maintenance;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class MaintenanceConflicts {
    public static final String UPDATE_IN_PROGRESS = "UPDATE_IN_PROGRESS";
    public static final String UPDATE_DATABASE_MOVING = "UPDATE_DATABASE_MOVING";
    public static final String UPDATE_STORAGE_MOVING = "UPDATE_STORAGE_MOVING";
    public static final String UPDATE_IMPORT_RUNNING = "UPDATE_IMPORT_RUNNING";
    public static final String DATABASE_UPDATE_INSTALLING = "DATABASE_UPDATE_INSTALLING";
    public static final String DATABASE_MOVE_RUNNING = "DATABASE_MOVE_RUNNING";
    public static final String DATABASE_STORAGE_MOVING = "DATABASE_STORAGE_MOVING";
    public static final String DATABASE_IMPORT_RUNNING = "DATABASE_IMPORT_RUNNING";
    public static final String STORAGE_UPDATE_INSTALLING = "STORAGE_UPDATE_INSTALLING";
    public static final String STORAGE_DATABASE_MOVING = "STORAGE_DATABASE_MOVING";
    public static final String STORAGE_IMPORT_RUNNING = "STORAGE_IMPORT_RUNNING";
    public static final String IMPORT_UPDATE_INSTALLING = "IMPORT_UPDATE_INSTALLING";
    public static final String IMPORT_DATABASE_MOVING = "IMPORT_DATABASE_MOVING";
    public static final String IMPORT_STORAGE_MOVING = "IMPORT_STORAGE_MOVING";
    public static final String IMPORT_ACTIVE = "IMPORT_ACTIVE";
    public static final String HOSTED_UPDATE_INSTALLING = "UPDATE_INSTALLING";
    public static final String HOSTED_DATABASE_MOVING = "DATABASE_MOVING";
    public static final String HOSTED_STORAGE_MOVING = "STORAGE_MOVING";
    public static final String HOSTED_PLUGIN_IMPORT_ACTIVE = "PLUGIN_IMPORT_ACTIVE";

    private static final Map<MaintenanceKind, Map<MaintenanceKind, Entry>> TABLE = table();

    private MaintenanceConflicts() {
    }

    public static Optional<MaintenanceConflict> between(MaintenanceKind starting, MaintenanceKind running) {
        return Optional.ofNullable(TABLE.get(starting)).map(row -> row.get(running))
            .map(entry -> new MaintenanceConflict(starting, running, entry.code(), entry.message()));
    }

    private static Map<MaintenanceKind, Map<MaintenanceKind, Entry>> table() {
        Map<MaintenanceKind, Map<MaintenanceKind, Entry>> table = new EnumMap<>(MaintenanceKind.class);
        String importRunning = "Wait until the import finishes";
        table.put(MaintenanceKind.UPDATE, row(
            new Entry(UPDATE_IN_PROGRESS, "An update is already being installed"),
            null,
            new Entry(UPDATE_DATABASE_MOVING, "Wait until the database is moved before updating modl"),
            new Entry(UPDATE_STORAGE_MOVING, "Wait until the uploaded files are moved before updating modl"),
            new Entry(UPDATE_IMPORT_RUNNING, importRunning + " before updating modl"),
            new Entry(UPDATE_IMPORT_RUNNING, importRunning + " before updating modl")));
        table.put(MaintenanceKind.SERVER_ROLLOUT, row(
            new Entry(UPDATE_IN_PROGRESS, "An update is already being installed"),
            null,
            new Entry(UPDATE_DATABASE_MOVING, "Wait until the database is moved before updating modl"),
            new Entry(UPDATE_STORAGE_MOVING, "Wait until the uploaded files are moved before updating modl"),
            new Entry(UPDATE_IMPORT_RUNNING, importRunning + " before updating modl"),
            new Entry(UPDATE_IMPORT_RUNNING, importRunning + " before updating modl")));
        table.put(MaintenanceKind.DATABASE_MOVE, row(
            new Entry(DATABASE_UPDATE_INSTALLING, "Wait until the update is installed before moving the database"),
            new Entry(DATABASE_UPDATE_INSTALLING, "Wait until the update is installed before moving the database"),
            new Entry(DATABASE_MOVE_RUNNING, "The database is already being moved"),
            new Entry(DATABASE_STORAGE_MOVING, "Wait until the uploaded files are moved before moving the database"),
            new Entry(DATABASE_IMPORT_RUNNING, importRunning + " before moving the database"),
            new Entry(DATABASE_IMPORT_RUNNING, importRunning + " before moving the database")));
        table.put(MaintenanceKind.STORAGE_MOVE, row(
            new Entry(STORAGE_UPDATE_INSTALLING, "Wait until the update is installed before changing the uploaded files"),
            new Entry(STORAGE_UPDATE_INSTALLING, "Wait until the update is installed before changing the uploaded files"),
            new Entry(STORAGE_DATABASE_MOVING, "Wait until the database is moved before changing the uploaded files"),
            null,
            new Entry(STORAGE_IMPORT_RUNNING, importRunning + " before moving the uploaded files"),
            new Entry(STORAGE_IMPORT_RUNNING, importRunning + " before moving the uploaded files")));
        table.put(MaintenanceKind.PLUGIN_IMPORT, row(
            new Entry(IMPORT_UPDATE_INSTALLING, "modl is installing an update. Try again when it has restarted."),
            new Entry(IMPORT_UPDATE_INSTALLING, "modl is installing an update. Try again when it has restarted."),
            new Entry(IMPORT_DATABASE_MOVING, "modl is moving to another database. Try again when the move finishes."),
            new Entry(IMPORT_STORAGE_MOVING, "Uploaded files are being moved to another storage. Try again when the move finishes."),
            null,
            new Entry(IMPORT_ACTIVE, "An import is already running")));
        table.put(MaintenanceKind.HOSTED_IMPORT, row(
            new Entry(HOSTED_UPDATE_INSTALLING, "modl is installing an update"),
            new Entry(HOSTED_UPDATE_INSTALLING, "modl is installing an update"),
            new Entry(HOSTED_DATABASE_MOVING, "modl is moving to another database"),
            new Entry(HOSTED_STORAGE_MOVING, "Uploaded files are being moved to another storage"),
            new Entry(HOSTED_PLUGIN_IMPORT_ACTIVE, "A plugin import is running"),
            null));
        return table;
    }

    private static Map<MaintenanceKind, Entry> row(@Nullable Entry update, @Nullable Entry serverRollout, @Nullable Entry databaseMove,
                                                   @Nullable Entry storageMove, @Nullable Entry pluginImport, @Nullable Entry hostedImport) {
        Map<MaintenanceKind, Entry> row = new EnumMap<>(MaintenanceKind.class);
        put(row, MaintenanceKind.UPDATE, update);
        put(row, MaintenanceKind.SERVER_ROLLOUT, serverRollout);
        put(row, MaintenanceKind.DATABASE_MOVE, databaseMove);
        put(row, MaintenanceKind.STORAGE_MOVE, storageMove);
        put(row, MaintenanceKind.PLUGIN_IMPORT, pluginImport);
        put(row, MaintenanceKind.HOSTED_IMPORT, hostedImport);
        return row;
    }

    private static void put(Map<MaintenanceKind, Entry> row, MaintenanceKind running, @Nullable Entry entry) {
        if (entry != null) {
            row.put(running, entry);
        }
    }

    private record Entry(String code, String message) {
    }
}
