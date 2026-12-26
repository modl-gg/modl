package gg.modl.backend.knowledgebase.repository;

import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface KnowledgebaseArticleRepository {
    void insert(KnowledgebaseArticle article);

    List<KnowledgebaseArticleSummary> findAllSummaries();

    List<KnowledgebaseArticle> findByCategoryOrdered(String categoryId);

    List<KnowledgebaseArticleSummary> findPublicSummariesByCategoryIds(Collection<String> categoryIds);

    Optional<KnowledgebaseArticle> findPublicByIdOrSlug(String idOrSlug);

    Optional<KnowledgebaseArticle> findById(String id);

    Optional<KnowledgebaseArticle> findInCategory(String categoryId, String id);

    int findMaxOrdinalInCategory(String categoryId);

    boolean existsBySlug(String slug);

    boolean existsMentioning(String text);

    KnowledgebaseArticle update(KnowledgebaseArticle stored, KnowledgebaseArticlePatch patch);

    boolean deleteInCategory(String categoryId, String id);

    List<KnowledgebaseArticleSummary> searchPublic(String searchQuery, int limit);

    void reorder(String categoryId, List<String> ids);
}
