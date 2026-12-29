package gg.modl.backend.theme.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.FieldChanges;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.StorageOrigins;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.theme.data.PublicSiteTheme;
import org.springframework.stereotype.Service;

@Service
public class PublicThemeService {
    private static final FieldChanges<PublicSiteTheme> CHANGES = FieldChanges.<PublicSiteTheme>summarizedAs(
            "Changed the public site theme: ")
        .compare("primary color", PublicSiteTheme::primaryColor)
        .compare("accent color", PublicSiteTheme::accentColor)
        .compare("background color", PublicSiteTheme::backgroundColor)
        .compare("background image", PublicSiteTheme::backgroundImageUrl)
        .compare("font", PublicSiteTheme::font)
        .compare("corner radius", PublicSiteTheme::radius)
        .compare("default color scheme", PublicSiteTheme::colorScheme)
        .build();

    private final CachedSettingsDocument<PublicSiteTheme> document;
    private final PanelActionAuditor auditor;
    private final UnitOfWork unitOfWork;
    private final StorageOrigins storageOrigins;
    private final StoredMediaLinks mediaLinks;

    public PublicThemeService(SettingsDocumentService documents, UnitOfWork unitOfWork, PanelActionAuditor auditor,
                              StorageOrigins storageOrigins, StoredMediaLinks mediaLinks) {
        this.document = new CachedSettingsDocument<>(SettingsType.PUBLIC_THEME,
            SettingsCodec.withoutDefaults(PublicSiteTheme.class, () -> PublicSiteTheme.DEFAULT), documents, unitOfWork);
        this.auditor = auditor;
        this.unitOfWork = unitOfWork;
        this.storageOrigins = storageOrigins;
        this.mediaLinks = mediaLinks;
    }

    public PublicSiteTheme current() {
        return withCurrentLinks(document.current());
    }

    public VersionedSettings<PublicSiteTheme> versioned() {
        VersionedSettings<PublicSiteTheme> stored = document.versioned();
        return new VersionedSettings<>(withCurrentLinks(stored.data()), stored.version(), stored.updatedAt());
    }

    private PublicSiteTheme withCurrentLinks(PublicSiteTheme theme) {
        return new PublicSiteTheme(theme.primaryColor(), theme.accentColor(), theme.backgroundColor(),
            mediaLinks.current(theme.backgroundImageUrl()), theme.font(), theme.radius(), theme.colorScheme());
    }

    public VersionedSettings<PublicSiteTheme> change(Server server, String actorEmail, long expectedVersion,
                                                     PublicSiteTheme requested) {
        PublicSiteTheme validated = PublicThemeValues.validated(requested, storageOrigins.origins());
        return unitOfWork.write(() -> {
            SettingsWrite<PublicSiteTheme> written = document.changeExpecting(expectedVersion, stored -> validated);
            CHANGES.summary(withCurrentLinks(written.before()), written.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary));
            return written.after();
        });
    }
}
