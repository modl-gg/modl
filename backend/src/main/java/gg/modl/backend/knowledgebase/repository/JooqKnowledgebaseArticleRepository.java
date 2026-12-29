package gg.modl.backend.knowledgebase.repository;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;
import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;

import gg.modl.backend.content.ContentRows;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.InsertIfAbsent;
import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.jooq.Indexes;
import gg.modl.backend.database.jooq.tables.records.KnowledgebaseArticlesRecord;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.database.text.FreeText;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record6;
import org.jooq.Records;
import org.jooq.SelectLimitStep;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqKnowledgebaseArticleRepository implements KnowledgebaseArticleRepository {
    private static final List<SortField<?>> DISPLAY_ORDER = List.of(
        KNOWLEDGEBASE_ARTICLES.ORDINAL.asc(), KNOWLEDGEBASE_ARTICLES.CREATED_AT.asc(), KNOWLEDGEBASE_ARTICLES.ID.asc());
    private static final int NO_ORDINAL = -1;

    private final DSLContext dsl;
    private final UnitOfWork unitOfWork;
    private final InsertIfAbsent insertIfAbsent;

    @Override
    public void insert(KnowledgebaseArticle article) {
        KnowledgebaseArticlesRecord row = new KnowledgebaseArticlesRecord();
        row.setId(TextLimits.require(KNOWLEDGEBASE_ARTICLES.ID, article.getId()));
        row.setCategoryId(TextLimits.require(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID, article.getCategoryId()));
        row.setTitle(TextLimits.require(KNOWLEDGEBASE_ARTICLES.TITLE, article.getTitle()));
        row.setSlug(TextLimits.require(KNOWLEDGEBASE_ARTICLES.SLUG, article.getSlug()));
        row.setContent(article.getContent());
        row.setOrdinal(article.getOrdinal());
        row.setIsVisible(article.isVisible());
        row.setIsStarter(article.isStarter());
        row.setCreatedAt(article.getCreatedAt());
        row.setUpdatedAt(article.getUpdatedAt());
        if (!insertIfAbsent.on(KNOWLEDGEBASE_ARTICLES, Indexes.UQ_KNOWLEDGEBASE_ARTICLES_SLUG).insert(row)) {
            throw new ConcurrentUpdateException("Another article took the slug " + article.getSlug());
        }
    }

    @Override
    public List<KnowledgebaseArticleSummary> findAllSummaries() {
        return findSummaries(DSL.noCondition());
    }

    @Override
    public List<KnowledgebaseArticle> findByCategoryOrdered(String categoryId) {
        return dsl.selectFrom(KNOWLEDGEBASE_ARTICLES)
            .where(ColumnLookups.matches(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID, categoryId))
            .orderBy(DISPLAY_ORDER)
            .fetch()
            .map(JooqKnowledgebaseArticleRepository::toArticle);
    }

    @Override
    public List<KnowledgebaseArticleSummary> findPublicSummariesByCategoryIds(Collection<String> categoryIds) {
        return InClauseChunks.<String, KnowledgebaseArticleSummary>collect(
            ColumnLookups.matchable(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID, categoryIds),
            chunk -> findSummaries(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID.in(chunk).and(publiclyVisible())));
    }

    @Override
    public Optional<KnowledgebaseArticle> findPublicByIdOrSlug(String idOrSlug) {
        return findOne(ColumnLookups.matches(KNOWLEDGEBASE_ARTICLES.ID, idOrSlug).and(publiclyVisible()))
            .or(() -> findOne(ColumnLookups.matches(KNOWLEDGEBASE_ARTICLES.SLUG, idOrSlug).and(publiclyVisible())));
    }

    @Override
    public Optional<KnowledgebaseArticle> findById(String id) {
        return findOne(ColumnLookups.matches(KNOWLEDGEBASE_ARTICLES.ID, id));
    }

    @Override
    public Optional<KnowledgebaseArticle> findInCategory(String categoryId, String id) {
        return findOne(inCategory(categoryId, id));
    }

    @Override
    public int findMaxOrdinalInCategory(String categoryId) {
        return dsl.select(DSL.coalesce(DSL.max(KNOWLEDGEBASE_ARTICLES.ORDINAL), NO_ORDINAL))
            .from(KNOWLEDGEBASE_ARTICLES)
            .where(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID.eq(categoryId))
            .fetchSingle()
            .value1();
    }

    @Override
    public boolean existsBySlug(String slug) {
        return dsl.fetchExists(KNOWLEDGEBASE_ARTICLES, KNOWLEDGEBASE_ARTICLES.SLUG.eq(slug));
    }

    @Override
    public boolean existsMentioning(String text) {
        return dsl.fetchExists(KNOWLEDGEBASE_ARTICLES, KNOWLEDGEBASE_ARTICLES.CONTENT.contains(text));
    }

    @Override
    public KnowledgebaseArticle update(KnowledgebaseArticle stored, KnowledgebaseArticlePatch patch) {
        Map<Field<?>, Object> changes = new LinkedHashMap<>();
        changes.put(KNOWLEDGEBASE_ARTICLES.UPDATED_AT, patch.updatedAt());
        ContentRows.putIfPresent(changes, KNOWLEDGEBASE_ARTICLES.TITLE,
            TextLimits.requireIfPresent(KNOWLEDGEBASE_ARTICLES.TITLE, patch.title()));
        ContentRows.putIfPresent(changes, KNOWLEDGEBASE_ARTICLES.CONTENT, patch.content());
        ContentRows.putIfPresent(changes, KNOWLEDGEBASE_ARTICLES.IS_VISIBLE, patch.visible());
        if (patch.changesText()) {
            changes.put(KNOWLEDGEBASE_ARTICLES.IS_STARTER, false);
        }
        int updated = dsl.update(KNOWLEDGEBASE_ARTICLES)
            .set(changes)
            .where(inCategory(stored.getCategoryId(), stored.getId()))
            .and(KNOWLEDGEBASE_ARTICLES.UPDATED_AT.eq(stored.getUpdatedAt()))
            .execute();
        if (updated == 0) {
            throw new ConcurrentUpdateException("Article " + stored.getId() + " was changed meanwhile");
        }
        return findById(stored.getId()).orElseThrow();
    }

    @Override
    public boolean deleteInCategory(String categoryId, String id) {
        return dsl.deleteFrom(KNOWLEDGEBASE_ARTICLES).where(inCategory(categoryId, id)).execute() > 0;
    }

    @Override
    public List<KnowledgebaseArticleSummary> searchPublic(String searchQuery, int limit) {
        Condition matches = FreeText.contains(KNOWLEDGEBASE_ARTICLES.TITLE, searchQuery)
            .or(FreeText.contains(KNOWLEDGEBASE_ARTICLES.CONTENT, searchQuery));
        return unitOfWork.search(() -> summariesWhere(publiclyVisible().and(matches))
            .limit(limit)
            .fetch(Records.mapping(KnowledgebaseArticleSummary::new)));
    }

    @Override
    public void reorder(String categoryId, List<String> ids) {
        ContentRows.renumber(dsl, KNOWLEDGEBASE_ARTICLES, KNOWLEDGEBASE_ARTICLES.ID, KNOWLEDGEBASE_ARTICLES.ORDINAL,
            ids, KNOWLEDGEBASE_ARTICLES.CATEGORY_ID.eq(categoryId));
    }

    private static Condition publiclyVisible() {
        return KNOWLEDGEBASE_ARTICLES.IS_VISIBLE.eq(true).and(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID.in(
            DSL.select(KNOWLEDGEBASE_CATEGORIES.ID).from(KNOWLEDGEBASE_CATEGORIES).where(KNOWLEDGEBASE_CATEGORIES.IS_VISIBLE.eq(true))));
    }

    private static Condition inCategory(String categoryId, String id) {
        return ColumnLookups.matches(KNOWLEDGEBASE_ARTICLES.ID, id)
            .and(ColumnLookups.matches(KNOWLEDGEBASE_ARTICLES.CATEGORY_ID, categoryId));
    }

    private List<KnowledgebaseArticleSummary> findSummaries(Condition condition) {
        return summariesWhere(condition).fetch(Records.mapping(KnowledgebaseArticleSummary::new));
    }

    private SelectLimitStep<Record6<String, String, String, String, Integer, Boolean>> summariesWhere(Condition condition) {
        return dsl.select(KNOWLEDGEBASE_ARTICLES.ID, KNOWLEDGEBASE_ARTICLES.CATEGORY_ID, KNOWLEDGEBASE_ARTICLES.TITLE,
                KNOWLEDGEBASE_ARTICLES.SLUG, KNOWLEDGEBASE_ARTICLES.ORDINAL, KNOWLEDGEBASE_ARTICLES.IS_VISIBLE)
            .from(KNOWLEDGEBASE_ARTICLES)
            .where(condition)
            .orderBy(DISPLAY_ORDER);
    }

    private Optional<KnowledgebaseArticle> findOne(Condition condition) {
        return dsl.selectFrom(KNOWLEDGEBASE_ARTICLES)
            .where(condition)
            .fetchOptional()
            .map(JooqKnowledgebaseArticleRepository::toArticle);
    }

    private static KnowledgebaseArticle toArticle(KnowledgebaseArticlesRecord row) {
        return KnowledgebaseArticle.builder()
            .id(row.getId())
            .title(row.getTitle())
            .slug(row.getSlug())
            .content(row.getContent())
            .categoryId(row.getCategoryId())
            .ordinal(row.getOrdinal())
            .isVisible(row.getIsVisible())
            .starter(row.getIsStarter())
            .createdAt(row.getCreatedAt())
            .updatedAt(row.getUpdatedAt())
            .build();
    }
}
