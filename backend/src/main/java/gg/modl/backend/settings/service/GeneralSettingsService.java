package gg.modl.backend.settings.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.InstanceService;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.instance.ServerNames;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.data.SupportedLanguages;
import gg.modl.backend.storage.service.StoredMediaLinks;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class GeneralSettingsService {
    static final String SERVER_NAME_MANAGED_CODE = "SERVER_NAME_MANAGED_BY_CONFIG";
    static final String PUBLIC_URL_MANAGED_CODE = "PUBLIC_URL_MANAGED_BY_CONFIG";
    static final String ICON_URL_TOO_LONG_CODE = "ICON_URL_TOO_LONG";
    private static final int MAX_URL_LENGTH = 2048;
    private static final String HOMEPAGE_ICON_URL = "homepageIconUrl";
    private static final String PANEL_ICON_URL = "panelIconUrl";
    private static final String DEFAULT_LANGUAGE = "defaultLanguage";
    private static final String BLANK_SERVER_NAME_MESSAGE = "The server name cannot be empty";
    private static final String INVALID_ARGUMENT_CODE = "INVALID_ARGUMENT";
    private static final String MANAGED_PUBLIC_URL_MESSAGE =
        "The panel URL is set by MODL_PUBLIC_URL or connection.yml (embedded.public-url) and cannot be changed from the panel";
    private static final String MANAGED_SERVER_NAME_MESSAGE =
        "The server name is set by MODL_SERVER_NAME and cannot be changed from the panel";
    private static final String INVALID_PUBLIC_URL_MESSAGE =
        "The panel URL must be an http(s) origin such as https://panel.example.com";

    private final PublicUrls publicUrls;
    private final InstanceService instanceService;
    private final InstanceProperties instanceProperties;
    private final UnitOfWork unitOfWork;
    private final StoredMediaLinks mediaLinks;
    private final VersionedSettingsSupport<GeneralSettings> support;

    public GeneralSettingsService(
        SettingsDocumentService settingsDocumentService,
        UnitOfWork unitOfWork,
        PublicUrls publicUrls,
        InstanceService instanceService,
        InstanceProperties instanceProperties,
        StoredMediaLinks mediaLinks
    ) {
        this.unitOfWork = unitOfWork;
        this.publicUrls = publicUrls;
        this.instanceService = instanceService;
        this.instanceProperties = instanceProperties;
        this.mediaLinks = mediaLinks;
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.GENERAL, this::mapToGeneralSettings,
            data -> codec().decodeForWrite(data));
    }

    public GeneralSettings getGeneralSettings(Server server) {
        return withInstanceIdentity(server, support.get(server));
    }

    public VersionedSettings<GeneralSettings> getGeneralSettingsState(Server server) {
        return withInstanceIdentity(server, support.state(server));
    }

    private VersionedSettings<GeneralSettings> withInstanceIdentity(Server server, VersionedSettings<GeneralSettings> state) {
        return new VersionedSettings<>(withInstanceIdentity(server, state.data()), state.version(), state.updatedAt());
    }

    private GeneralSettings withInstanceIdentity(Server server, GeneralSettings settings) {
        return settings.toBuilder()
            .homepageIconUrl(mediaLinks.current(settings.getHomepageIconUrl()))
            .panelIconUrl(mediaLinks.current(settings.getPanelIconUrl()))
            .serverDisplayName(server.getServerName())
            .publicUrl(publicUrls.origin())
            .publicUrlManagedByConfig(publicUrls.isManagedByConfig())
            .serverNameManaged(isServerNameManaged())
            .build();
    }

    private boolean isServerNameManaged() {
        return instanceProperties.configuredServerName().isPresent();
    }

    private GeneralSettings mapToGeneralSettings(Map<String, Object> data) {
        GeneralSettings mapped = codec().decode(data);
        return GeneralSettings.builder()
            .homepageIconUrl(storedOrEmpty(mapped.getHomepageIconUrl()))
            .panelIconUrl(storedOrEmpty(mapped.getPanelIconUrl()))
            .defaultLanguage(resolveLanguage(mapped.getDefaultLanguage()))
            .build();
    }

    private String resolveLanguage(String value) {
        return SupportedLanguages.isSupported(value) ? value : SupportedLanguages.DEFAULT;
    }

    private SettingsCodec<GeneralSettings> codec() {
        return SettingsCodec.withoutDefaults(GeneralSettings.class, this::defaultGeneralSettings);
    }

    private static String storedOrEmpty(@Nullable String value) {
        return value != null ? value : "";
    }

    private GeneralSettings defaultGeneralSettings() {
        return GeneralSettings.builder()
            .homepageIconUrl("")
            .panelIconUrl("")
            .defaultLanguage(SupportedLanguages.DEFAULT)
            .build();
    }

    VersionedSettings<GeneralSettings> patchGeneralSettings(
        Server server,
        long expectedVersion,
        GeneralSettings patch,
        Consumer<SettingsWrite<GeneralSettings>> inTheSameUnit
    ) {
        requireIconUrlWithinLimit(patch.getHomepageIconUrl());
        requireIconUrlWithinLimit(patch.getPanelIconUrl());
        Optional<String> serverNameChange = requestedServerNameChange(server, patch.getServerDisplayName());
        Optional<String> publicUrlChange = requestedPublicUrlChange(patch.getPublicUrl());
        SavedIdentity saved = unitOfWork.write(() -> {
            GeneralSettings before = getGeneralSettings(server);
            VersionedSettings<GeneralSettings> settings =
                saveDocument(server, expectedVersion, patch, serverNameChange.isPresent() || publicUrlChange.isPresent());
            Server renamed = serverNameChange.map(instanceService::changeServerName).orElse(server);
            publicUrlChange.ifPresent(instanceService::changePublicUrl);
            inTheSameUnit.accept(new SettingsWrite<>(before, new VersionedSettings<>(
                withInstanceIdentity(renamed, settings.data()).toBuilder().publicUrl(publicUrlChange.orElse(before.getPublicUrl())).build(),
                settings.version(), settings.updatedAt())));
            return new SavedIdentity(renamed, settings);
        });
        return withInstanceIdentity(saved.server(), saved.settings());
    }

    private VersionedSettings<GeneralSettings> saveDocument(Server server, long expectedVersion, GeneralSettings patch,
                                                           boolean identityChanges) {
        return identityChanges
            ? support.revise(server, expectedVersion, data -> patched(data, patch))
            : support.update(server, expectedVersion, data -> patched(data, patch));
    }

    private Map<String, Object> patched(Map<String, Object> data, GeneralSettings patch) {
        putIconUrlIfNotNull(data, HOMEPAGE_ICON_URL, patch.getHomepageIconUrl());
        putIconUrlIfNotNull(data, PANEL_ICON_URL, patch.getPanelIconUrl());
        putLanguageIfNotNull(data, patch.getDefaultLanguage());
        return data;
    }

    private Optional<String> requestedServerNameChange(Server server, @Nullable String requested) {
        if (requested == null) {
            return Optional.empty();
        }
        if (!ServerNames.fits(requested)) {
            throw new ValidationException("The server name can be at most " + ServerNames.MAX_LENGTH + " characters",
                INVALID_ARGUMENT_CODE);
        }
        String name = ServerNames.trimmed(requested).orElseThrow(() -> new ValidationException(BLANK_SERVER_NAME_MESSAGE));
        if (name.equals(server.getServerName())) {
            return Optional.empty();
        }
        if (isServerNameManaged()) {
            throw new ConflictException(MANAGED_SERVER_NAME_MESSAGE, SERVER_NAME_MANAGED_CODE);
        }
        return Optional.of(name);
    }

    private Optional<String> requestedPublicUrlChange(@Nullable String requested) {
        if (requested == null) {
            return Optional.empty();
        }
        HttpOrigin origin = HttpOrigin.parseExact(requested)
            .orElseThrow(() -> new ValidationException(INVALID_PUBLIC_URL_MESSAGE));
        if (publicUrls.knownOrigin().filter(origin::equals).isPresent()) {
            return Optional.empty();
        }
        if (publicUrls.isManagedByConfig()) {
            throw new ConflictException(MANAGED_PUBLIC_URL_MESSAGE, PUBLIC_URL_MANAGED_CODE);
        }
        return Optional.of(origin.value());
    }

    private static void putIconUrlIfNotNull(Map<String, Object> data, String key, @Nullable String value) {
        if (value != null) {
            data.put(key, value.trim());
        }
    }

    private static void requireIconUrlWithinLimit(@Nullable String value) {
        if (value != null) {
            String trimmed = value.trim();
            if (trimmed.codePointCount(0, trimmed.length()) > MAX_URL_LENGTH) {
                throw new ValidationException("An icon URL can be at most " + MAX_URL_LENGTH + " characters long", ICON_URL_TOO_LONG_CODE);
            }
        }
    }

    private void putLanguageIfNotNull(Map<String, Object> data, @Nullable String value) {
        if (value == null) {
            return;
        }
        String language = value.trim();
        if (!SupportedLanguages.isSupported(language)) {
            throw new ValidationException("Unsupported default language: " + language);
        }
        data.put(DEFAULT_LANGUAGE, language);
    }

    private record SavedIdentity(Server server, VersionedSettings<GeneralSettings> settings) {
    }
}
