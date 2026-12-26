package gg.modl.backend.knowledgebase.service;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.validation.RequiredText;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticlePatch;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleRepository;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleSummary;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseCategoryRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.proto.modl.v1.CreateArticleRequest;
import gg.modl.proto.modl.v1.UpdateArticleRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class KnowledgebaseArticleService {
    public static final String ARTICLE_CHANGED_CODE = "KNOWLEDGEBASE_ARTICLE_CHANGED";

    private static final int MAX_SEARCH_RESULTS = 20;
    private static final Duration SMALLEST_UPDATE_STEP = Duration.ofMillis(1);

    private final KnowledgebaseArticleRepository articleRepository;
    private final KnowledgebaseCategoryRepository categoryRepository;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final StoredMediaLinks mediaLinks;
    private final ArticleMedia articleMedia;

    public List<KnowledgebaseArticle> getArticlesByCategory(Server server, String categoryId) {
        return articleRepository.findByCategoryOrdered(categoryId).stream().map(this::current).toList();
    }

    public Map<String, List<KnowledgebaseArticleSummary>> getAllArticlesGroupedByCategory() {
        return groupedByCategory(articleRepository.findAllSummaries());
    }

    public Map<String, List<KnowledgebaseArticleSummary>> getPublicArticlesGroupedByCategoryIds(Collection<String> categoryIds) {
        return groupedByCategory(articleRepository.findPublicSummariesByCategoryIds(categoryIds));
    }

    public Optional<KnowledgebaseArticle> getPublicArticle(Server server, String idOrSlug) {
        return articleRepository.findPublicByIdOrSlug(idOrSlug).map(this::current);
    }

    public Optional<KnowledgebaseArticle> getArticle(Server server, String categoryId, String id) {
        return articleRepository.findInCategory(categoryId, id).map(this::current);
    }

    public KnowledgebaseArticle createArticle(Server server, String categoryId, CreateArticleRequest request) {
        return current(unitOfWork.write(() -> insertArticle(categoryId, request)));
    }

    private KnowledgebaseArticle insertArticle(String categoryId, CreateArticleRequest request) {
        if (categoryRepository.findById(categoryId).isEmpty()) {
            throw KnowledgebaseNotFound.category();
        }
        String id = EntityIds.next();
        Instant now = clock.instant();
        articleRepository.insert(KnowledgebaseArticle.builder()
            .id(id)
            .title(request.getTitle())
            .slug(KnowledgebaseSlugs.unused(request.getTitle(), id, KNOWLEDGEBASE_ARTICLES.SLUG, articleRepository::existsBySlug))
            .content(request.getContent())
            .categoryId(categoryId)
            .ordinal(articleRepository.findMaxOrdinalInCategory(categoryId) + 1)
            .isVisible(!request.hasIsVisible() || request.getIsVisible())
            .createdAt(now)
            .updatedAt(now)
            .build());
        articleMedia.attach(request.getContent());
        return articleRepository.findById(id).orElseThrow();
    }

    public Optional<KnowledgebaseArticle> updateArticle(Server server, String categoryId, String id, UpdateArticleRequest request) {
        return unitOfWork.write(() -> articleRepository.findInCategory(categoryId, id).map(stored -> change(stored, request)))
            .map(this::current);
    }

    private KnowledgebaseArticle change(KnowledgebaseArticle stored, UpdateArticleRequest request) {
        requireUnchanged(stored, request);
        KnowledgebaseArticlePatch patch = patchOf(stored, request);
        if (patch.isEmpty()) {
            return stored;
        }
        KnowledgebaseArticle updated = articleRepository.update(stored, patch);
        if (patch.content() != null) {
            articleMedia.replaced(stored.getContent(), patch.content());
        }
        return updated;
    }

    private static void requireUnchanged(KnowledgebaseArticle stored, UpdateArticleRequest request) {
        if (request.hasExpectedUpdatedAt() && request.getExpectedUpdatedAt() != stored.getUpdatedAt().toEpochMilli()) {
            throw new ConflictException("This article was changed meanwhile", ARTICLE_CHANGED_CODE);
        }
    }

    private KnowledgebaseArticlePatch patchOf(KnowledgebaseArticle stored, UpdateArticleRequest request) {
        String title = RequiredText.notBlankIfPresent(request.hasTitle() ? request.getTitle() : null, "The article title");
        String content = RequiredText.notBlankIfPresent(request.hasContent() ? request.getContent() : null, "The article content");
        boolean sameVisibility = !request.hasIsVisible() || request.getIsVisible() == stored.isVisible();
        return KnowledgebaseArticlePatch.builder()
            .title(stored.getTitle().equals(title) ? null : title)
            .content(isContentOf(stored, content) ? null : content)
            .visible(sameVisibility ? null : request.getIsVisible())
            .updatedAt(updatedAfter(stored))
            .build();
    }

    private boolean isContentOf(KnowledgebaseArticle stored, @Nullable String content) {
        return content != null
            && (content.equals(stored.getContent()) || content.equals(mediaLinks.inTextIfPresent(stored.getContent())));
    }

    private Instant updatedAfter(KnowledgebaseArticle stored) {
        Instant now = clock.instant();
        Instant earliest = stored.getUpdatedAt().plus(SMALLEST_UPDATE_STEP);
        return now.isBefore(earliest) ? earliest : now;
    }

    public boolean deleteArticle(Server server, String categoryId, String id) {
        return unitOfWork.write(() -> {
            Optional<KnowledgebaseArticle> stored = articleRepository.findInCategory(categoryId, id);
            boolean deleted = articleRepository.deleteInCategory(categoryId, id);
            articleMedia.removed(stored.stream().toList());
            return deleted;
        });
    }

    public List<KnowledgebaseArticleSummary> searchPublicArticles(String searchQuery) {
        return articleRepository.searchPublic(searchQuery, MAX_SEARCH_RESULTS);
    }

    public void reorderArticles(Server server, String categoryId, List<String> ids) {
        unitOfWork.write(() -> articleRepository.reorder(categoryId, ids));
    }

    private KnowledgebaseArticle current(KnowledgebaseArticle article) {
        return article.toBuilder().content(mediaLinks.inTextIfPresent(article.getContent())).build();
    }

    private static Map<String, List<KnowledgebaseArticleSummary>> groupedByCategory(List<KnowledgebaseArticleSummary> articles) {
        return articles.stream().collect(Collectors.groupingBy(KnowledgebaseArticleSummary::categoryId));
    }
}
