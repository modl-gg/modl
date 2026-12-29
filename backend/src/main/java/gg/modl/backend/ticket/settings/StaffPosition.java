package gg.modl.backend.ticket.settings;

import java.util.Locale;

enum StaffPosition {
    MODERATOR("Moderator", "1753244183109"),
    BUILDER("Builder", "1753244277605"),
    DEVELOPER("Developer", "1753244282540"),
    MEDIA("Media", "1753244286527");

    private final String title;
    private final String sectionId;

    StaffPosition(String title, String sectionId) {
        this.title = title;
        this.sectionId = sectionId;
    }

    String title() {
        return title;
    }

    String sectionId() {
        return sectionId;
    }

    String nameInText() {
        return title.toLowerCase(Locale.ROOT);
    }
}
