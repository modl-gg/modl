package gg.modl.backend.infrastructure.validation;

import static org.assertj.core.api.Assertions.assertThat;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.google.protobuf.Message;
import gg.modl.backend.theme.service.CustomCssPolicy;
import gg.modl.backend.theme.service.CustomCssViolation;
import gg.modl.proto.modl.v1.HomepageCardActionType;
import gg.modl.proto.modl.v1.HomepageCardDraft;
import gg.modl.proto.modl.v1.HomepageCardsUpdate;
import gg.modl.proto.modl.v1.HomepageSettings;
import gg.modl.proto.modl.v1.PublicColorScheme;
import gg.modl.proto.modl.v1.PublicTheme;
import gg.modl.proto.modl.v1.PublicThemeFont;
import gg.modl.proto.modl.v1.PublicThemeRadius;
import gg.modl.proto.modl.v1.UpdateHomepageSettingsRequest;
import gg.modl.proto.modl.v1.UpdatePublicCustomCssRequest;
import gg.modl.proto.modl.v1.UpdatePublicThemeRequest;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PublicSiteRequestRulesTest {
    private static final PublicTheme DEFAULT_THEME = PublicTheme.newBuilder()
        .setFont(PublicThemeFont.PUBLIC_THEME_FONT_SYSTEM)
        .setRadius(PublicThemeRadius.PUBLIC_THEME_RADIUS_MEDIUM)
        .setColorScheme(PublicColorScheme.PUBLIC_COLOR_SCHEME_SYSTEM)
        .build();

    private final Validator validator = ValidatorFactory.newBuilder().build();

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void aCardWithoutATitleReachesTheHomepageService(String title) throws ValidationException {
        HomepageCardDraft card = HomepageCardDraft.newBuilder()
            .setTitle(title)
            .setActionType(HomepageCardActionType.HOMEPAGE_CARD_ACTION_TYPE_LINK)
            .setActionUrl("/rules")
            .build();

        assertPassesRequestRules(UpdateHomepageSettingsRequest.newBuilder()
            .setSettings(HomepageSettings.getDefaultInstance())
            .setCardsUpdate(HomepageCardsUpdate.newBuilder().addCards(card))
            .build());
    }

    @ParameterizedTest
    @ValueSource(strings = {"red", "#12345", "#1234567"})
    void aMalformedColorReachesTheThemeService(String color) throws ValidationException {
        assertPassesRequestRules(themeRequest(theme -> theme.setPrimaryColor(color)));
        assertPassesRequestRules(themeRequest(theme -> theme.setAccentColor(color)));
        assertPassesRequestRules(themeRequest(theme -> theme.setBackgroundColor(color)));
    }

    @Test
    void anOverlongBackgroundImageReachesTheThemeService() throws ValidationException {
        assertPassesRequestRules(themeRequest(theme -> theme.setBackgroundImageUrl("https://cdn.example.com/" + "a".repeat(4096))));
    }

    @Test
    void anOversizedStylesheetReachesTheCustomCssPolicy() throws ValidationException {
        String css = "/*" + "a".repeat(CustomCssPolicy.MAX_BYTES) + "*/";

        assertPassesRequestRules(UpdatePublicCustomCssRequest.newBuilder().setCss(css).build());
        assertThat(CustomCssPolicy.violation(css)).contains(CustomCssViolation.TOO_LARGE);
    }

    private void assertPassesRequestRules(Message request) throws ValidationException {
        assertThat(validator.validate(request).toProto().getViolationsList()).isEmpty();
    }

    private static UpdatePublicThemeRequest themeRequest(UnaryOperator<PublicTheme.Builder> change) {
        return UpdatePublicThemeRequest.newBuilder().setTheme(change.apply(DEFAULT_THEME.toBuilder())).build();
    }
}
