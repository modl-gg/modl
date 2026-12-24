package gg.modl.backend.status;

public enum StatusSection {
    INSTANCE("instance", "Instance"),
    NETWORK("network", "Network"),
    DATABASE("database", "Database"),
    STORAGE("storage", "Storage"),
    BACKUPS("backups", "Backups"),
    EMAIL("email", "Email"),
    AI("ai", "AI moderation"),
    TRANSCRIPTION("transcription", "Transcription"),
    VOICE("voice", "Voice chat"),
    UPDATES("updates", "Updates");

    private final String id;
    private final String title;

    StatusSection(String id, String title) {
        this.id = id;
        this.title = title;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }
}
