package gg.modl.backend.knowledgebase.service;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.validation.RequiredText;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticlePatch;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleRepository;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseCategoryRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.proto.modl.v1.CreateArticleRequest;
import gg.modl.proto.modl.v1.UpdateArticleRequest;
import java.time.Clock;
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
    private static final int MAX_SEARCH_RESULTS = 20;

    private final KnowledgebaseArticleRepository articleRepository;
    private final KnowledgebaseCategoryRepository categoryRepository;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final StoredMediaLinks mediaLinks;

    public List<KnowledgebaseArticle> getArticlesByCategory(Server server, String categoryId) {
        return current(articleRepository.findByCategoryOrdered(categoryId));
    }

    public Map<String, List<KnowledgebaseArticle>> getAllArticlesGroupedByCategory(Server server) {
        return groupedByCategory(current(articleRepository.findAll()));
    }

    public List<KnowledgebaseArticle> getPublicArticlesByCategory(Server server, String categoryId) {
        return current(articleRepository.findPublicByCategoryOrdered(categoryId));
    }

    public Map<String, List<KnowledgebaseArticle>> getPublicArticlesGroupedByCategoryIds(Server server, Collection<String> categoryIds) {
        return groupedByCategory(current(articleRepository.findPublicByCategoryIdsOrdered(categoryIds)));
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
            throw new ResourceNotFoundException("Category not found");
        }
        String id = EntityIds.next();
        Instant now = clock.instant();
        articleRepository.insert(KnowledgebaseArticle.builder()
            .id(id)
            .title(request.getTitle())
            .slug(unusedSlug(request.getTitle(), id, null))
            .content(request.getContent())
            .categoryId(categoryId)
            .ordinal(articleRepository.findMaxOrdinalInCategory(categoryId) + 1)
            .isVisible(!request.hasIsVisible() || request.getIsVisible())
            .createdAt(now)
            .updatedAt(now)
            .build());
        return articleRepository.findById(id).orElseThrow();
    }

    public Optional<KnowledgebaseArticle> updateArticle(Server server, String categoryId, String id, UpdateArticleRequest request) {
        return unitOfWork.write(() -> articleRepository.update(categoryId, id, patchOf(id, request))).map(this::current);
    }

    private KnowledgebaseArticlePatch patchOf(String id, UpdateArticleRequest request) {
        String title = RequiredText.notBlankIfPresent(request.hasTitle() ? request.getTitle() : null, "The article title");
        return KnowledgebaseArticlePatch.builder()
            .title(title)
            .slug(title != null ? unusedSlug(title, id, id) : null)
            .content(RequiredText.notBlankIfPresent(request.hasContent() ? request.getContent() : null, "The article content"))
            .visible(request.hasIsVisible() ? request.getIsVisible() : null)
            .updatedAt(clock.instant())
            .build();
    }

    public boolean deleteArticle(Server server, String categoryId, String id) {
        return unitOfWork.write(() -> articleRepository.deleteInCategory(categoryId, id));
    }

    public List<KnowledgebaseArticle> searchPublicArticles(Server server, String searchQuery) {
        return current(articleRepository.searchPublic(searchQuery, MAX_SEARCH_RESULTS));
    }

    public void reorderArticles(Server server, String categoryId, List<String> ids) {
        unitOfWork.write(() -> articleRepository.reorder(categoryId, ids));
    }

    private String unusedSlug(String title, String articleId, @Nullable String excludedId) {
        return KnowledgebaseSlugs.unused(title, articleId, KNOWLEDGEBASE_ARTICLES.SLUG,
            slug -> articleRepository.existsBySlug(slug, excludedId));
    }

    private List<KnowledgebaseArticle> current(List<KnowledgebaseArticle> articles) {
        return articles.stream().map(this::current).toList();
    }

    private KnowledgebaseArticle current(KnowledgebaseArticle article) {
        return article.toBuilder().content(mediaLinks.inTextIfPresent(article.getContent())).build();
    }

    private static Map<String, List<KnowledgebaseArticle>> groupedByCategory(List<KnowledgebaseArticle> articles) {
        return articles.stream().collect(Collectors.groupingBy(KnowledgebaseArticle::getCategoryId));
    }
}
