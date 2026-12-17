package gg.modl.backend.storage;

public enum StorageFolder {
    HOMEPAGE_ICON("icons_homepage"),
    PANEL_ICON("icons_panel"),
    THEME_BACKGROUND("theme_background");

    private final String folderName;

    StorageFolder(String folderName) {
        this.folderName = folderName;
    }

    public String folderName() {
        return folderName;
    }
}
