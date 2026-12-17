package gg.modl.backend.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class WebhookAvatarUrlsTest {
    private static final String PANEL_ORIGIN = "https://panel.example.com";

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        " ",
        "https://cdn.example.com/a.png",
        "http://cdn.example.com/a.png",
        " https://cdn.example.com/a.png?size=128 ",
        "/v1/public/storage/modl_instance/icons/panel.png"
    })
    void acceptsNoAvatarAnHttpUrlOrAPanelPath(String avatar) {
        assertThat(WebhookAvatarUrls.isAllowed(avatar)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "avatar.png",
        "//cdn.example.com/a.png",
        "javascript:alert(1)",
        "data:image/png;base64,AAAA",
        "ftp://example.com/a.png",
        "https:///a.png",
        "/\\cdn.example.com/a.png",
        "not a url"
    })
    void refusesEveryOtherValue(String avatar) {
        assertThat(WebhookAvatarUrls.isAllowed(avatar)).isFalse();
        assertThat(WebhookAvatarUrls.resolve(avatar, PANEL_ORIGIN)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        " ",
        "/v1/storage/objects/modl_instance/icons_panel/62ba92fa.png",
        " /v1/storage/objects/modl_instance/icons_panel/62ba92fa.png ",
        "/v1/storage/objects/modl_instance/ICONS_PANEL/62ba92fa.png"
    })
    void noAvatarAndACopyOfAPanelIconUploadMeanThePanelIcon(String avatar) {
        assertThat(WebhookAvatarUrls.ownerChosen(avatar)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://cdn.example.com/a.png",
        "/v1/storage/objects/modl_instance/icons_homepage/62ba92fa.png",
        "/v1/storage/objects/modl_instance/icons_homepage/icons_panel/62ba92fa.png",
        "/v1/public/icons/panel.png"
    })
    void anyOtherAvatarIsTheOwnersChoice(String avatar) {
        assertThat(WebhookAvatarUrls.ownerChosen(avatar)).isEqualTo(avatar);
    }

    @Test
    void aPanelPathIsResolvedAgainstThePanelOriginAndAnAbsoluteUrlIsKept() {
        assertThat(WebhookAvatarUrls.resolve("/v1/public/icons/panel.png", PANEL_ORIGIN))
            .contains("https://panel.example.com/v1/public/icons/panel.png");
        assertThat(WebhookAvatarUrls.resolve(" https://cdn.example.com/a.png ", PANEL_ORIGIN))
            .contains("https://cdn.example.com/a.png");
        assertThat(WebhookAvatarUrls.resolve("", PANEL_ORIGIN)).isEmpty();
    }
}
