package gg.modl.backend.webhook;

import gg.modl.backend.storage.StorageFolders;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.service.StorageKeyUtils;
import java.net.URI;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class WebhookAvatarUrls {
    private static final String PANEL_ICON_FOLDER = StorageFolders.icon(StorageFolders.PANEL_ICON_NAME);

    private WebhookAvatarUrls() {
    }

    public static String ownerChosen(@Nullable String configured) {
        if (configured == null || configured.isBlank() || namesPanelIconUpload(configured.trim())) {
            return "";
        }
        return configured;
    }

    private static boolean namesPanelIconUpload(String avatar) {
        return StoredObjectRoute.keyOf(avatar)
            .map(StorageKeyUtils::folderOf)
            .filter(PANEL_ICON_FOLDER::equalsIgnoreCase)
            .isPresent();
    }

    public static boolean isAllowed(@Nullable String configured) {
        if (configured == null || configured.isBlank()) {
            return true;
        }
        String avatar = configured.trim();
        return isPanelPath(avatar) || isAbsoluteHttpUrl(avatar);
    }

    public static Optional<String> resolve(@Nullable String configured, String panelOrigin) {
        if (configured == null || configured.isBlank()) {
            return Optional.empty();
        }
        String avatar = configured.trim();
        String absolute = isPanelPath(avatar) ? panelOrigin + avatar : avatar;
        return isAbsoluteHttpUrl(absolute) ? Optional.of(absolute) : Optional.empty();
    }

    private static boolean isPanelPath(String avatar) {
        if (!avatar.startsWith("/") || avatar.startsWith("//")) {
            return false;
        }
        try {
            URI uri = URI.create(avatar);
            return uri.getScheme() == null && uri.getRawAuthority() == null;
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private static boolean isAbsoluteHttpUrl(String url) {
        try {
            URI uri = URI.create(url);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                && uri.getHost() != null;
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
