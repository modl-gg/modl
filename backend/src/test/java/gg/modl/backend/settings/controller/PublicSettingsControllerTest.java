package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.WebAuthnService;
import gg.modl.backend.auth.settings.SignInSettings;
import gg.modl.backend.auth.settings.SignInSettingsService;
import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.homepage.data.HomepageLayout;
import gg.modl.backend.homepage.service.HomepageSettingsService;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.theme.data.CustomStylesheet;
import gg.modl.backend.theme.data.PublicSiteTheme;
import gg.modl.backend.theme.service.CustomCssService;
import gg.modl.backend.theme.service.CustomCssService.PublishedStylesheet;
import gg.modl.backend.theme.service.PublicThemeService;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.ticket.settings.TicketFormSettingsService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class PublicSettingsControllerTest {
    private final HomepageSettingsService homepage = mock(HomepageSettingsService.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/public/settings");
    private final StorageLimitPolicy storageLimits = mock(StorageLimitPolicy.class);
    private PublicSettingsController controller;

    @BeforeEach
    void setUp() {
        GeneralSettingsService general = mock(GeneralSettingsService.class);
        TicketFormSettingsService forms = mock(TicketFormSettingsService.class);
        SignInSettingsService signIn = mock(SignInSettingsService.class);
        PublicThemeService themes = mock(PublicThemeService.class);
        CustomCssService stylesheets = mock(CustomCssService.class);
        WebAuthnService passkeys = mock(WebAuthnService.class);
        when(general.getGeneralSettings(any())).thenReturn(GeneralSettings.builder().serverDisplayName("Block Party").build());
        when(forms.getTicketFormSettings(any())).thenReturn(TicketFormSettings.builder().build());
        when(signIn.current()).thenReturn(SignInSettings.DEFAULTS);
        when(themes.current()).thenReturn(PublicSiteTheme.DEFAULT);
        when(stylesheets.published()).thenReturn(new PublishedStylesheet(new CustomStylesheet("", true), "0123456789abcdef"));
        when(passkeys.relyingPartyId()).thenReturn(Optional.empty());
        EmailCapability email = () -> false;
        controller = new PublicSettingsController(general, forms, email, signIn, themes, stylesheets, passkeys, homepage, storageLimits);
        request.setAttribute(RequestAttribute.SERVER, TestServers.server("Block Party", "owner@example.com"));
    }

    @Test
    void theHomepageIsAnnouncedAsShownWhileItIsOn() {
        when(homepage.current()).thenReturn(HomepageLayout.DEFAULT);

        assertThat(controller.getPublicSettings(request).getHomepageEnabled()).isTrue();
    }

    @Test
    void thePagesLearnWhenVisitorFilesNoLongerFit() {
        when(homepage.current()).thenReturn(HomepageLayout.DEFAULT);

        assertThat(controller.getPublicSettings(request).getVisitorStorageFull()).isTrue();
        when(storageLimits.acceptsVisitorFiles()).thenReturn(true);
        assertThat(controller.getPublicSettings(request).getVisitorStorageFull()).isFalse();
    }

    @Test
    void theHomepageIsAnnouncedAsHiddenOnceItIsOff() {
        when(homepage.current()).thenReturn(new HomepageLayout(false, "Since 2012", "", false, List.of()));

        assertThat(controller.getPublicSettings(request).getHomepageEnabled()).isFalse();
    }
}
