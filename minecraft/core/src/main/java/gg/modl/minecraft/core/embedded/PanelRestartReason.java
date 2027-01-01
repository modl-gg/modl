package gg.modl.minecraft.core.embedded;

public enum PanelRestartReason {
    UPDATE("Restarting the built-in panel to finish the update...",
            "The built-in panel did not start again for the update",
            "Restart the Minecraft server to finish or roll back the update."),
    DATABASE_MOVE("Restarting the built-in panel to finish moving the database...",
            "The built-in panel did not start again on its new database",
            "Restart the Minecraft server to finish moving the database."),
    UNRESPONSIVE("The built-in panel stopped answering. Restarting it...",
            "The built-in panel did not start again after it stopped answering",
            "Restart the Minecraft server to bring it back.");

    private final String starting;
    private final String notStarted;
    private final String remedy;

    PanelRestartReason(String starting, String notStarted, String remedy) {
        this.starting = starting;
        this.notStarted = notStarted;
        this.remedy = remedy;
    }

    public String starting() {
        return starting;
    }

    public String notStarted() {
        return notStarted;
    }

    public String remedy() {
        return remedy;
    }
}
