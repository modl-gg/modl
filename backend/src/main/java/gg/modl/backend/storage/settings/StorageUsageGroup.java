package gg.modl.backend.storage.settings;

import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageFolder;
import gg.modl.backend.storage.StorageNamespace;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

public enum StorageUsageGroup {
    REPLAYS(List.of()),
    VOICE(List.of()),
    EVIDENCE(List.of()),
    TICKETS(List.of()),
    ARTICLES(List.of()),
    ICONS(List.of(StorageFolder.HOMEPAGE_ICON, StorageFolder.PANEL_ICON, StorageFolder.THEME_BACKGROUND)),
    OTHER(List.of());

    private final List<StorageFolder> foldersOutsideMedia;

    StorageUsageGroup(List<StorageFolder> foldersOutsideMedia) {
        this.foldersOutsideMedia = foldersOutsideMedia;
    }

    static StorageUsageGroup of(MediaCategory category) {
        return switch (category) {
            case EVIDENCE -> EVIDENCE;
            case TICKET, APPEAL -> TICKETS;
            case ARTICLE -> ARTICLES;
            case SERVER_ICON -> ICONS;
            case REPLAY -> REPLAYS;
            case VOICE -> VOICE;
        };
    }

    List<String> keyPrefixes() {
        Stream<String> mediaFolders = Arrays.stream(MediaCategory.values())
            .filter(category -> of(category) == this)
            .flatMap(category -> category.keyFolders().stream());
        return Stream.concat(mediaFolders, foldersOutsideMedia.stream().map(StorageFolder::folderName))
            .map(folder -> StorageNamespace.KEY_PREFIX + folder + "/")
            .distinct()
            .toList();
    }
}
