package gg.modl.backend.homepage.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.addAll;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.nullToEmpty;

import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.homepage.service.HomepageCardService;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleSummary;
import gg.modl.proto.modl.v1.HomepageCardResponse;
import gg.modl.proto.modl.v1.PublicHomepageCardsResponse;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class HomepageProtoMapper {

    public PublicHomepageCardsResponse toPublicCardsResponse(List<HomepageCardService.EnrichedCardWithArticles> cards) {
        PublicHomepageCardsResponse.Builder builder = PublicHomepageCardsResponse.newBuilder();
        addAll(cards, this::toPublicCard, builder::addCards);
        return builder.build();
    }

    private HomepageCardResponse toPublicCard(HomepageCardService.EnrichedCardWithArticles enriched) {
        HomepageCard card = enriched.card();
        HomepageCardResponse.Builder builder = HomepageCardResponse.newBuilder()
            .setId(nullToEmpty(card.getId()))
            .setTitle(nullToEmpty(card.getTitle()))
            .setDescription(nullToEmpty(card.getDescription()))
            .setIcon(nullToEmpty(card.getIcon()))
            .setActionType(nullToEmpty(card.getActionType()))
            .setActionUrl(nullToEmpty(card.getActionUrl()))
            .setOrdinal(card.getOrdinal());
        KnowledgebaseCategory category = enriched.category();
        if (category != null) {
            HomepageCardResponse.EmbeddedCategory.Builder embedded =
                HomepageCardResponse.EmbeddedCategory.newBuilder()
                    .setId(nullToEmpty(category.getId()))
                    .setName(nullToEmpty(category.getName()))
                    .setSlug(nullToEmpty(category.getSlug()))
                    .setDescription(nullToEmpty(category.getDescription()));
            addAll(enriched.articles(), this::toArticleStub, embedded::addArticles);
            builder.setCategory(embedded);
        }
        return builder.build();
    }

    private HomepageCardResponse.ArticleStub toArticleStub(KnowledgebaseArticleSummary article) {
        return HomepageCardResponse.ArticleStub.newBuilder()
            .setId(article.id())
            .setTitle(article.title())
            .setSlug(article.slug())
            .setOrdinal(article.ordinal())
            .build();
    }
}
