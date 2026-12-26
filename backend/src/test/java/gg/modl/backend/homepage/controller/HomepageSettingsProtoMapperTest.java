package gg.modl.backend.homepage.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.homepage.data.FooterLink;
import gg.modl.backend.homepage.data.FooterLinkKind;
import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.homepage.data.HomepageCardAction;
import gg.modl.backend.homepage.data.HomepageCardEdit;
import gg.modl.backend.homepage.data.HomepageLayout;
import gg.modl.backend.homepage.data.PublishedHomepage;
import gg.modl.backend.homepage.service.HomepageCardService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.proto.modl.v1.HomepageCardActionType;
import gg.modl.proto.modl.v1.HomepageCardDraft;
import gg.modl.proto.modl.v1.HomepageCardsUpdate;
import gg.modl.proto.modl.v1.HomepageFooterLinkKind;
import gg.modl.proto.modl.v1.HomepageSettings;
import gg.modl.proto.modl.v1.HomepageSettingsEnvelope;
import gg.modl.proto.modl.v1.PublicHomepageResponse;
import gg.modl.proto.modl.v1.UpdateHomepageSettingsRequest;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class HomepageSettingsProtoMapperTest {
    private static final HomepageLayout SETTINGS = new HomepageLayout(true, "Since 2012", "play.example.net", true,
        List.of(new FooterLink("Store", "https://store.example.net", FooterLinkKind.STORE)));

    @Test
    void thePublicResponseCarriesThePlayerCountOnlyWhenPublished() {
        PublicHomepageResponse shown = HomepageSettingsProtoMapper.toPublicResponse(new PublishedHomepage(SETTINGS, OptionalInt.of(7)));
        PublicHomepageResponse hidden = HomepageSettingsProtoMapper.toPublicResponse(new PublishedHomepage(SETTINGS, OptionalInt.empty()));

        assertThat(shown.hasOnlinePlayers()).isTrue();
        assertThat(shown.getOnlinePlayers()).isEqualTo(7);
        assertThat(hidden.hasOnlinePlayers()).isFalse();
        assertThat(hidden.getTagline()).isEqualTo("Since 2012");
        assertThat(hidden.getServerAddress()).isEqualTo("play.example.net");
        assertThat(hidden.getFooterLinksList()).singleElement().satisfies(link -> {
            assertThat(link.getLabel()).isEqualTo("Store");
            assertThat(link.getUrl()).isEqualTo("https://store.example.net");
            assertThat(link.getKind()).isEqualTo(HomepageFooterLinkKind.HOMEPAGE_FOOTER_LINK_KIND_STORE);
        });
    }

    @Test
    void everyLinkKindSurvivesTheRoundTrip() {
        List<FooterLink> links = List.of(FooterLinkKind.values()).stream()
            .map(kind -> new FooterLink(kind.name(), "https://example.net", kind))
            .toList();
        HomepageLayout settings = new HomepageLayout(true, "", "", false, links);

        HomepageSettings wire = HomepageSettings.newBuilder()
            .addAllFooterLinks(HomepageSettingsProtoMapper.toPublicResponse(new PublishedHomepage(settings, OptionalInt.empty()))
                .getFooterLinksList())
            .build();

        assertThat(HomepageSettingsProtoMapper.editOf(wire).over(HomepageLayout.DEFAULT, 0)).isEqualTo(settings);
    }

    @Test
    void anEditWithoutTheSwitchLeavesItToTheStoredValue() {
        HomepageLayout hidden = new HomepageLayout(false, "", "", false, List.of(), 4);

        assertThat(HomepageSettingsProtoMapper.editOf(HomepageSettings.getDefaultInstance()).enabled()).isNull();
        assertThat(HomepageSettingsProtoMapper.editOf(HomepageSettings.getDefaultInstance()).over(hidden, 4)).isEqualTo(hidden);
        assertThat(HomepageSettingsProtoMapper.editOf(HomepageSettings.newBuilder().setEnabled(true).build()).over(hidden, 4).enabled())
            .isTrue();
    }

    @Test
    void theSettingsEnvelopeAlwaysCarriesTheSwitch() {
        HomepageSettingsEnvelope envelope = HomepageSettingsProtoMapper.toEnvelope(
            new VersionedSettings<>(new HomepageLayout(false, "", "", false, List.of()), 2, null), List.of());

        assertThat(envelope.getData().hasEnabled()).isTrue();
        assertThat(envelope.getData().getEnabled()).isFalse();
    }

    @Test
    void cardDraftsKeepTheirIdsAndMapTheActionType() {
        HomepageCardsUpdate update = HomepageCardsUpdate.newBuilder()
            .addCards(HomepageCardDraft.newBuilder().setId("c1").setTitle("Rules")
                .setActionType(HomepageCardActionType.HOMEPAGE_CARD_ACTION_TYPE_CATEGORY).setCategoryId("k1").setEnabled(true))
            .addCards(HomepageCardDraft.newBuilder().setTitle("Store").setActionUrl("https://store.example.net")
                .setActionType(HomepageCardActionType.HOMEPAGE_CARD_ACTION_TYPE_LINK))
            .build();

        assertThat(HomepageSettingsProtoMapper.cardsOf(UpdateHomepageSettingsRequest.newBuilder().setCardsUpdate(update).build()))
            .containsExactly(
                new HomepageCardEdit("c1", "Rules", "", "", HomepageCardAction.CATEGORY, "", "k1", true),
                new HomepageCardEdit(null, "Store", "", "", HomepageCardAction.LINK, "https://store.example.net", "", false));
    }

    @Test
    void anUpdateWithoutCardsLeavesThemAndAnEmptyUpdateClearsThem() {
        UpdateHomepageSettingsRequest withoutCards = UpdateHomepageSettingsRequest.newBuilder()
            .setSettings(HomepageSettings.newBuilder().setTagline("Since 2012")).build();
        UpdateHomepageSettingsRequest clearing = withoutCards.toBuilder()
            .setCardsUpdate(HomepageCardsUpdate.getDefaultInstance()).build();

        assertThat(HomepageSettingsProtoMapper.cardsOf(withoutCards)).isNull();
        assertThat(HomepageSettingsProtoMapper.cardsOf(clearing)).isEmpty();
    }

    @Test
    void theEnvelopeCarriesTheCardsBesideTheSettings() {
        HomepageCard card = HomepageCard.builder().id("c1").title("Rules").actionType("category_dropdown").categoryId("k1")
            .isEnabled(true).build();

        HomepageSettingsEnvelope envelope = HomepageSettingsProtoMapper.toEnvelope(new VersionedSettings<>(SETTINGS, 2, null),
            List.of(new HomepageCardService.EnrichedCard(card, new HomepageCardService.EmbeddedCategory("k1", "Server rules", "rules"))));

        assertThat(envelope.getCardsList()).singleElement().satisfies(draft -> {
            assertThat(draft.getId()).isEqualTo("c1");
            assertThat(draft.getTitle()).isEqualTo("Rules");
            assertThat(draft.getActionType()).isEqualTo(HomepageCardActionType.HOMEPAGE_CARD_ACTION_TYPE_CATEGORY);
            assertThat(draft.getCategoryId()).isEqualTo("k1");
            assertThat(draft.getCategoryName()).isEqualTo("Server rules");
            assertThat(draft.getEnabled()).isTrue();
        });
    }
}
