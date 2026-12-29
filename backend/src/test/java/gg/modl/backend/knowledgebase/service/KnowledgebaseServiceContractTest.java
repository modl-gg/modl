package gg.modl.backend.knowledgebase.service;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;
import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.knowledgebase.KnowledgebaseHarness;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageContractFixture;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.proto.modl.v1.CreateArticleRequest;
import gg.modl.proto.modl.v1.CreateCategoryRequest;
import gg.modl.proto.modl.v1.UpdateArticleRequest;
import gg.modl.proto.modl.v1.UpdateCategoryRequest;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class KnowledgebaseServiceContractTest {
    private static final int LONGEST_ACCEPTED_ARTICLE_TITLE = 256;
    private static final int LONGEST_ACCEPTED_CATEGORY_NAME = 128;

    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theLongestAcceptedTitleIsStoredWithACappedUniqueSlug(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            String categoryId = categories(database)
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build()).getId();
            KnowledgebaseArticleService articles = articles(database);
            String title = "a".repeat(LONGEST_ACCEPTED_ARTICLE_TITLE);
            int limit = TextLimits.limit(KNOWLEDGEBASE_ARTICLES.SLUG);

            List<String> slugs = new ArrayList<>();
            for (int copy = 0; copy < 11; copy++) {
                KnowledgebaseArticle stored = articles.createArticle(server, categoryId,
                    CreateArticleRequest.newBuilder().setTitle(title).setContent("Body").build());
                assertThat(stored.getTitle()).isEqualTo(title);
                slugs.add(stored.getSlug());
            }

            assertThat(slugs).doesNotHaveDuplicates().allSatisfy(slug -> assertThat(slug).hasSize(limit));
            assertThat(slugs.getFirst()).isEqualTo("a".repeat(limit));
            assertThat(slugs.get(1)).endsWith("-1");
            assertThat(slugs.getLast()).endsWith("-10");
        }
    }

    @SqlContractTest
    void textThatGrowsWhileBeingSlugifiedStillFitsItsColumn(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategory category = categories(database).createCategory(server,
                CreateCategoryRequest.newBuilder().setName("Ⅷ".repeat(LONGEST_ACCEPTED_CATEGORY_NAME)).build());
            KnowledgebaseArticle article = articles(database).createArticle(server, category.getId(), CreateArticleRequest.newBuilder()
                .setTitle("Ⅷ".repeat(LONGEST_ACCEPTED_ARTICLE_TITLE))
                .setContent("Body")
                .build());

            assertThat(category.getSlug().codePointCount(0, category.getSlug().length()))
                .isLessThanOrEqualTo(TextLimits.limit(KNOWLEDGEBASE_CATEGORIES.SLUG));
            assertThat(article.getSlug().codePointCount(0, article.getSlug().length()))
                .isLessThanOrEqualTo(TextLimits.limit(KNOWLEDGEBASE_ARTICLES.SLUG));
        }
    }

    @SqlContractTest
    void renamingAnArticleKeepsItsAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            String categoryId = categories(database)
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build()).getId();
            KnowledgebaseArticleService articles = articles(database);
            KnowledgebaseArticle article = articles.createArticle(server, categoryId,
                CreateArticleRequest.newBuilder().setTitle("How to join").setContent("Body").build());

            KnowledgebaseArticle renamed = articles.updateArticle(server, categoryId, article.getId(),
                UpdateArticleRequest.newBuilder().setTitle("Joining the server").build()).orElseThrow();

            assertThat(renamed.getTitle()).isEqualTo("Joining the server");
            assertThat(renamed.getSlug()).isEqualTo("how-to-join");
            assertThat(articles.getPublicArticle(server, "how-to-join")).contains(renamed);
        }
    }

    @SqlContractTest
    void articlesAreNumberedWithinTheirCategoryOncePerRequest(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            String categoryId = categories(database)
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build()).getId();
            KnowledgebaseArticleService articles = articles(database);
            CreateArticleRequest request = CreateArticleRequest.newBuilder().setTitle("How to join").setContent("Body").build();

            articles.createArticle(server, categoryId, request);
            articles.createArticle(server, categoryId, request);

            assertThat(articles.getArticlesByCategory(server, categoryId))
                .extracting(KnowledgebaseArticle::getSlug, KnowledgebaseArticle::getOrdinal)
                .containsExactly(tuple("how-to-join", 0), tuple("how-to-join-1", 1));
        }
    }

    @SqlContractTest
    void anArticleForAMissingCategoryIsNotFound(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            KnowledgebaseArticleService articles = articles(database);
            CreateArticleRequest request = CreateArticleRequest.newBuilder().setTitle("Lost").setContent("Body").build();

            assertThatThrownBy(() -> articles.createArticle(server, "missing", request))
                .isInstanceOfSatisfying(ResourceNotFoundException.class,
                    notFound -> assertThat(notFound.getMachineCode()).isEqualTo(KnowledgebaseNotFound.CATEGORY_CODE));
            assertThat(database.dsl().fetchCount(KNOWLEDGEBASE_ARTICLES)).isZero();
        }
    }

    @SqlContractTest
    void deletingACategoryDeletesItsArticles(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            String categoryId = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("News").build()).getId();
            articles(database).createArticle(server, categoryId,
                CreateArticleRequest.newBuilder().setTitle("Update").setContent("Body").build());

            assertThat(categories.deleteCategory(server, categoryId)).isTrue();

            assertThat(database.dsl().fetchCount(KNOWLEDGEBASE_ARTICLES)).isZero();
        }
    }

    @SqlContractTest
    void anEmptyDescriptionClearsTheCategoryDescription(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            String categoryId = categories.createCategory(server,
                CreateCategoryRequest.newBuilder().setName("Rules").setDescription("Server rules").build()).getId();

            KnowledgebaseCategory updated = categories.updateCategory(server, categoryId,
                UpdateCategoryRequest.newBuilder().setName("Rules").setDescription("").build()).orElseThrow();

            assertThat(updated.getName()).isEqualTo("Rules");
            assertThat(updated.getDescription()).isNullOrEmpty();
            assertThat(database.dsl().select(KNOWLEDGEBASE_CATEGORIES.DESCRIPTION).from(KNOWLEDGEBASE_CATEGORIES)
                .where(KNOWLEDGEBASE_CATEGORIES.ID.eq(categoryId)).fetchSingle().value1()).isNullOrEmpty();
        }
    }

    @SqlContractTest
    void anUpdateWithoutADescriptionKeepsTheCategoryDescription(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            String categoryId = categories.createCategory(server,
                CreateCategoryRequest.newBuilder().setName("Rules").setDescription("Server rules").build()).getId();

            KnowledgebaseCategory updated = categories.updateCategory(server, categoryId,
                UpdateCategoryRequest.newBuilder().setName("Server rules").build()).orElseThrow();

            assertThat(updated.getDescription()).isEqualTo("Server rules");
        }
    }

    @SqlContractTest
    void categoriesWithTheSameSlugGetSuffixes(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            CreateCategoryRequest news = CreateCategoryRequest.newBuilder().setName("News").build();
            KnowledgebaseCategory first = categories.createCategory(server, news);
            KnowledgebaseCategory second = categories.createCategory(server, news);
            KnowledgebaseCategory other = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build());

            assertThat(first.getSlug()).isEqualTo("news");
            assertThat(second.getSlug()).isEqualTo("news-1");
            assertThat(categories.updateCategory(server, first.getId(), UpdateCategoryRequest.newBuilder().setName("News!").build()))
                .get().extracting(KnowledgebaseCategory::getSlug).isEqualTo("news");
            assertThat(categories.updateCategory(server, other.getId(), UpdateCategoryRequest.newBuilder().setName("News").build()))
                .get().extracting(KnowledgebaseCategory::getSlug).isEqualTo("guides");
        }
    }

    @SqlContractTest
    void namesWithoutLatinLettersFallBackToTheId(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            KnowledgebaseCategory rules = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("Правила").build());
            KnowledgebaseCategory news = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("Новости").build());
            KnowledgebaseCategory renamed = categories.updateCategory(server, news.getId(),
                UpdateCategoryRequest.newBuilder().setName("规则").build()).orElseThrow();

            assertThat(rules.getSlug()).isEqualTo(rules.getId());
            assertThat(news.getSlug()).isEqualTo(news.getId());
            assertThat(renamed.getSlug()).isEqualTo(news.getId());
        }
    }

    @SqlContractTest
    void articleTitlesWithoutLatinLettersFallBackToTheId(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            String categoryId = categories(database)
                .createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build()).getId();
            KnowledgebaseArticleService articles = articles(database);
            KnowledgebaseArticle rules = articles.createArticle(server, categoryId,
                CreateArticleRequest.newBuilder().setTitle("Правила").setContent("Body").build());
            KnowledgebaseArticle guide = articles.createArticle(server, categoryId,
                CreateArticleRequest.newBuilder().setTitle("Руководство").setContent("Body").build());
            KnowledgebaseArticle join = articles.createArticle(server, categoryId,
                CreateArticleRequest.newBuilder().setTitle("How to join").setContent("Body").build());

            assertThat(rules.getSlug()).isEqualTo(rules.getId());
            assertThat(guide.getSlug()).isEqualTo(guide.getId());
            assertThat(articles.getPublicArticle(server, rules.getSlug())).contains(rules);
            assertThat(join.getSlug()).isEqualTo("how-to-join");
        }
    }

    @SqlContractTest
    void anArticleIsChangedOnlyThroughItsOwnCategory(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            String home = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build()).getId();
            String elsewhere = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("News").build()).getId();
            KnowledgebaseArticleService articles = articles(database);
            KnowledgebaseArticle article = articles.createArticle(server, home,
                CreateArticleRequest.newBuilder().setTitle("How to join").setContent("Body").build());

            assertThat(articles.getArticle(server, elsewhere, article.getId())).isEmpty();
            assertThat(articles.updateArticle(server, elsewhere, article.getId(),
                UpdateArticleRequest.newBuilder().setContent("Changed").build())).isEmpty();
            assertThat(articles.deleteArticle(server, elsewhere, article.getId())).isFalse();
            assertThat(articles.getArticle(server, home, article.getId())).contains(article);
            assertThat(articles.deleteArticle(server, home, article.getId())).isTrue();
        }
    }

    @SqlContractTest
    void articlesOfAHiddenCategoryAreNotPublic(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseCategoryService categories = categories(database);
            String categoryId = categories.createCategory(server, CreateCategoryRequest.newBuilder().setName("Staff").build()).getId();
            KnowledgebaseArticleService articles = articles(database);
            KnowledgebaseArticle article = articles.createArticle(server, categoryId,
                CreateArticleRequest.newBuilder().setTitle("Procedures").setContent("Body").build());

            assertThat(articles.getPublicArticle(server, article.getSlug())).contains(article);
            categories.updateCategory(server, categoryId, UpdateCategoryRequest.newBuilder().setIsVisible(false).build());

            assertThat(articles.getPublicArticle(server, article.getId())).isEmpty();
            assertThat(articles.getPublicArticle(server, article.getSlug())).isEmpty();
            assertThat(articles.getPublicArticlesGroupedByCategoryIds(List.of(categoryId))).isEmpty();
            assertThat(articles.searchPublicArticles("")).isEmpty();
        }
    }

    @SqlContractTest
    void aSaveWithoutAnEditOrWithOnlyAnotherVisibilityKeepsAStarterArticle(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseArticleService articles = articles(database);
            KnowledgebaseArticle starter = starterArticle(database);
            database.clock().advance(Duration.ofMinutes(5));

            assertThat(articles.updateArticle(server, starter.getCategoryId(), starter.getId(), UpdateArticleRequest.newBuilder()
                .setTitle(starter.getTitle()).setContent("Body").setIsVisible(true).build())).contains(starter);
            assertThat(articles.updateArticle(server, starter.getCategoryId(), starter.getId(),
                UpdateArticleRequest.newBuilder().setTitle(starter.getTitle()).setContent("Body").setIsVisible(false).build()))
                .get().satisfies(hidden -> {
                    assertThat(hidden.isVisible()).isFalse();
                    assertThat(hidden.isStarter()).isTrue();
                    assertThat(hidden.getUpdatedAt()).isEqualTo(database.clock().instant());
                });
            assertThat(articles.updateArticle(server, starter.getCategoryId(), starter.getId(),
                UpdateArticleRequest.newBuilder().setContent("Our rules").build()))
                .get().extracting(KnowledgebaseArticle::isStarter).isEqualTo(false);
        }
    }

    @SqlContractTest
    void anArticleChangedMeanwhileIsNotOverwritten(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseArticleService articles = articles(database);
            KnowledgebaseArticle opened = starterArticle(database);
            KnowledgebaseArticle first = articles.updateArticle(server, opened.getCategoryId(), opened.getId(),
                expecting(opened).setContent("First edit").build()).orElseThrow();

            assertThat(first.getUpdatedAt()).as("the clock did not move, yet both versions differ").isAfter(opened.getUpdatedAt());
            assertThatThrownBy(() -> articles.updateArticle(server, opened.getCategoryId(), opened.getId(),
                expecting(opened).setContent("Second edit").build()))
                .isInstanceOfSatisfying(ConflictException.class, conflict ->
                    assertThat(conflict.getMachineCode()).isEqualTo(KnowledgebaseArticleService.ARTICLE_CHANGED_CODE));
            assertThat(articles.getArticle(server, opened.getCategoryId(), opened.getId())).contains(first);
            assertThat(articles.updateArticle(server, opened.getCategoryId(), opened.getId(),
                expecting(first).setContent("Second edit").build()))
                .get().extracting(KnowledgebaseArticle::getContent).isEqualTo("Second edit");
        }
    }

    @SqlContractTest
    void savingAnArticleAttachesItsFilesAndRemovingALinkReleasesThem(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(storage.database());
            String categoryId = category(knowledgebase);
            String relative = upload(storage, "relative.png");
            String absolute = upload(storage, "absolute.png");
            String elsewhere = upload(storage, "unused.png");
            KnowledgebaseArticle article = article(knowledgebase, categoryId, "![a](" + StoredObjectRoute.of(relative) + ") and "
                + KnowledgebaseHarness.PANEL_ORIGIN + StoredObjectRoute.of(absolute) + ".");

            assertThat(storage.unattachedExpiryOf(relative)).isNull();
            assertThat(storage.unattachedExpiryOf(absolute)).isNull();
            assertThat(storage.unattachedExpiryOf(elsewhere)).isNotNull();

            knowledgebase.articles().updateArticle(server, categoryId, article.getId(),
                UpdateArticleRequest.newBuilder().setContent("![a](" + StoredObjectRoute.of(relative) + ")").build());

            assertThat(storage.unattachedExpiryOf(relative)).isNull();
            assertThat(storage.unattachedExpiryOf(absolute))
                .isEqualTo(storage.database().clock().instant().plus(KnowledgebaseHarness.UPLOAD_LIFETIME));
        }
    }

    @SqlContractTest
    void aFileAnotherArticleStillShowsIsKeptUntilTheLastOneIsDeleted(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(storage.database());
            String categoryId = category(knowledgebase);
            String shared = upload(storage, "shared.png");
            String text = "![a](" + StoredObjectRoute.of(shared) + ")";
            KnowledgebaseArticle first = article(knowledgebase, categoryId, text);
            KnowledgebaseArticle second = article(knowledgebase, categoryId, text);

            knowledgebase.articles().updateArticle(server, categoryId, first.getId(),
                UpdateArticleRequest.newBuilder().setContent("No image").build());
            assertThat(storage.unattachedExpiryOf(shared)).isNull();

            assertThat(knowledgebase.articles().deleteArticle(server, categoryId, second.getId())).isTrue();
            assertThat(storage.unattachedExpiryOf(shared)).isNotNull();
        }
    }

    @SqlContractTest
    void deletingACategoryReleasesTheFilesOfItsArticlesOnly(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(storage.database());
            String deleted = category(knowledgebase);
            String kept = category(knowledgebase);
            String own = upload(storage, "own.png");
            String shared = upload(storage, "shared.png");
            article(knowledgebase, deleted, StoredObjectRoute.of(own) + " " + StoredObjectRoute.of(shared));
            article(knowledgebase, kept, StoredObjectRoute.of(shared));

            assertThat(knowledgebase.categories().deleteCategory(server, deleted)).isTrue();

            assertThat(storage.unattachedExpiryOf(own)).isNotNull();
            assertThat(storage.unattachedExpiryOf(shared)).isNull();
        }
    }

    @SqlContractTest
    void aLinkToAFileThatBelongsToATicketIsNeverTouched(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, dataDirectory, new RetryInjection())) {
            KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(storage.database());
            String ticketFile = StorageKeyUtils.buildKey(MediaCategory.TICKET, "shot.png", null);
            storage.file(ticketFile, 10);
            String categoryId = category(knowledgebase);
            KnowledgebaseArticle article = article(knowledgebase, categoryId, StoredObjectRoute.of(ticketFile));

            knowledgebase.articles().deleteArticle(server, categoryId, article.getId());

            assertThat(storage.unattachedExpiryOf(ticketFile)).isNull();
        }
    }

    private static UpdateArticleRequest.Builder expecting(KnowledgebaseArticle article) {
        return UpdateArticleRequest.newBuilder().setExpectedUpdatedAt(article.getUpdatedAt().toEpochMilli());
    }

    private KnowledgebaseArticle starterArticle(SqlTestDatabase database) {
        KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(database);
        KnowledgebaseArticle starter = KnowledgebaseArticle.builder()
            .id("starter").categoryId(category(knowledgebase)).title("Server rules").slug("server-rules").content("Body")
            .isVisible(true).starter(true).createdAt(SqlTestDatabase.START).updatedAt(database.clock().instant())
            .build();
        database.unitOfWork().write(() -> knowledgebase.articleRows().insert(starter));
        return starter;
    }

    private String category(KnowledgebaseHarness knowledgebase) {
        return knowledgebase.categories().createCategory(server, CreateCategoryRequest.newBuilder().setName("Guides").build()).getId();
    }

    private KnowledgebaseArticle article(KnowledgebaseHarness knowledgebase, String categoryId, String content) {
        return knowledgebase.articles().createArticle(server, categoryId,
            CreateArticleRequest.newBuilder().setTitle("Guide").setContent(content).build());
    }

    private static String upload(StorageContractFixture storage, String fileName) {
        String key = StorageKeyUtils.buildKey(MediaCategory.ARTICLE, fileName, null);
        storage.file(key, 10, StorageContractFixture.START, StorageContractFixture.START.plusSeconds(60));
        return key;
    }

    private static KnowledgebaseCategoryService categories(SqlTestDatabase database) {
        return KnowledgebaseHarness.on(database).categories();
    }

    private static KnowledgebaseArticleService articles(SqlTestDatabase database) {
        return KnowledgebaseHarness.on(database).articles();
    }
}
