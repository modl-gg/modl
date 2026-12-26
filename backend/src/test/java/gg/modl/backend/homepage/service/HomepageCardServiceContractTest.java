package gg.modl.backend.homepage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.homepage.data.HomepageCardAction;
import gg.modl.backend.homepage.data.HomepageCardEdit;
import gg.modl.backend.homepage.repository.JooqHomepageCardRepository;
import gg.modl.backend.homepage.service.HomepageCardService.EnrichedCardWithArticles;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.knowledgebase.KnowledgebaseHarness;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleSummary;
import gg.modl.backend.knowledgebase.service.KnowledgebaseArticleService;
import gg.modl.backend.knowledgebase.service.KnowledgebaseCategoryService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.proto.modl.v1.CreateArticleRequest;
import gg.modl.proto.modl.v1.CreateCategoryRequest;
import gg.modl.proto.modl.v1.UpdateCategoryRequest;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class HomepageCardServiceContractTest {
    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void cardsShowTheirCategoryWithItsVisibleArticlesAndSurviveARetry(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Services services = Services.on(database);
            KnowledgebaseCategory category = services.categories()
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Rules").build());
            KnowledgebaseArticle shown = services.articles().createArticle(server, category.getId(),
                CreateArticleRequest.newBuilder().setTitle("Chat").setContent("Be nice").build());
            services.articles().createArticle(server, category.getId(),
                CreateArticleRequest.newBuilder().setTitle("Draft").setContent("Later").setIsVisible(false).build());

            boolean changed = replace(database, services, List.of(
                category(null, "Rules", category.getId()),
                link(null, "Appeal", "/appeal")));

            assertThat(changed).isTrue();
            assertThat(services.cardRows().findAllOrdered())
                .extracting(HomepageCard::getTitle, HomepageCard::getOrdinal, HomepageCard::getCategoryId)
                .containsExactly(tuple("Rules", 0, category.getId()), tuple("Appeal", 1, null));
            List<EnrichedCardWithArticles> visible = services.cards().getVisibleCardsEnrichedWithArticles();
            assertThat(visible).extracting(EnrichedCardWithArticles::category).containsExactly(category, null);
            assertThat(visible.get(0).articles()).containsExactly(
                new KnowledgebaseArticleSummary(shown.getId(), category.getId(), "Chat", "chat", 0, true));
            assertThat(visible.get(1).articles()).isEmpty();
        }
    }

    @SqlContractTest
    void aCardOnAHiddenCategoryShowsNoCategoryOrArticlesPublicly(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Services services = Services.on(database);
            KnowledgebaseCategory category = services.categories()
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Staff").build());
            services.articles().createArticle(server, category.getId(),
                CreateArticleRequest.newBuilder().setTitle("Procedures").setContent("Internal").build());
            replace(database, services, List.of(category(null, "Staff", category.getId())));
            services.categories().updateCategory(server, category.getId(), UpdateCategoryRequest.newBuilder().setIsVisible(false).build());

            List<EnrichedCardWithArticles> visible = services.cards().getVisibleCardsEnrichedWithArticles();

            assertThat(visible).singleElement().satisfies(card -> {
                assertThat(card.category()).isNull();
                assertThat(card.articles()).isEmpty();
            });
            assertThat(services.cards().getAllCardsEnriched()).singleElement()
                .satisfies(card -> assertThat(card.category()).isNotNull());
        }
    }

    @SqlContractTest
    void aReplacementUpdatesKeptCardsAddsNewOnesDropsTheRestAndFollowsTheGivenOrder(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Services services = Services.on(database);
            replace(database, services, List.of(link(null, "One", "/one"), link(null, "Two", "/two"), link(null, "Three", "/three")));
            List<HomepageCard> seeded = services.cardRows().findAllOrdered();
            String one = seeded.get(0).getId();
            String three = seeded.get(2).getId();

            boolean changed = replace(database, services, List.of(
                link(three, "Third", "https://example.com/three"), link(null, "New", "/new"), link(one, "One", "/one")));

            assertThat(changed).isTrue();
            List<HomepageCard> cards = services.cardRows().findAllOrdered();
            assertThat(cards).extracting(HomepageCard::getTitle, HomepageCard::getActionUrl, HomepageCard::getOrdinal)
                .containsExactly(tuple("Third", "https://example.com/three", 0), tuple("New", "/new", 1), tuple("One", "/one", 2));
            assertThat(cards.get(0).getId()).isEqualTo(three);
            assertThat(cards.get(2).getId()).isEqualTo(one);
            List<HomepageCardEdit> unchanged = cards.stream()
                .map(card -> link(card.getId(), card.getTitle(), card.getActionUrl()))
                .toList();
            assertThat(replace(database, services, unchanged)).isFalse();
        }
    }

    @SqlContractTest
    void aCategoryCardNamingAMissingCategoryIsRefusedAndChangesNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Services services = Services.on(database);
            KnowledgebaseCategory category = services.categories()
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Rules").build());
            replace(database, services, List.of(link(null, "Appeal", "/appeal")));
            List<HomepageCard> before = services.cardRows().findAllOrdered();

            assertThatThrownBy(() -> replace(database, services, List.of(
                category(null, "Rules", category.getId()), category(null, "Gone", "missing-category"))))
                .isInstanceOfSatisfying(ValidationException.class,
                    error -> assertThat(error.getMachineCode()).isEqualTo(HomepageCardValues.CARD_INVALID_CODE));
            assertThat(services.cardRows().findAllOrdered()).isEqualTo(before);

            assertThat(replace(database, services, List.of(category(null, "Rules", category.getId())))).isTrue();
            assertThat(services.cardRows().findAllOrdered()).extracting(HomepageCard::getCategoryId)
                .containsExactly(category.getId());
        }
    }

    private static boolean replace(SqlTestDatabase database, Services services, List<HomepageCardEdit> edits) {
        return database.unitOfWork().write(() -> services.cards().replaceWith(edits));
    }

    private static HomepageCardEdit link(@Nullable String id, String title, String url) {
        return new HomepageCardEdit(id, title, "", "", HomepageCardAction.LINK, url, "", true);
    }

    private static HomepageCardEdit category(@Nullable String id, String title, String categoryId) {
        return new HomepageCardEdit(id, title, "", "", HomepageCardAction.CATEGORY, "", categoryId, true);
    }

    private record Services(HomepageCardService cards, JooqHomepageCardRepository cardRows, KnowledgebaseCategoryService categories,
                            KnowledgebaseArticleService articles) {
        static Services on(SqlTestDatabase database) {
            KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(database);
            JooqHomepageCardRepository cardRows = new JooqHomepageCardRepository(database.dsl());
            HomepageCardService cards = new HomepageCardService(cardRows, knowledgebase.categoryRows(), knowledgebase.articles(),
                database.unitOfWork(), database.clock());
            return new Services(cards, cardRows, knowledgebase.categories(), knowledgebase.articles());
        }
    }
}
