package gg.modl.backend.knowledgebase;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.knowledgebase.repository.JooqKnowledgebaseArticleRepository;
import gg.modl.backend.knowledgebase.repository.JooqKnowledgebaseCategoryRepository;
import gg.modl.backend.knowledgebase.service.ArticleMedia;
import gg.modl.backend.knowledgebase.service.KnowledgebaseArticleService;
import gg.modl.backend.knowledgebase.service.KnowledgebaseCategoryDeletionListener;
import gg.modl.backend.knowledgebase.service.KnowledgebaseCategoryService;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.UnattachedUploadProperties;
import gg.modl.backend.storage.repository.JooqAttachedFileRepository;
import gg.modl.backend.storage.repository.JooqStorageFileRepository;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import gg.modl.backend.storage.service.UploadAttachments;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.time.Duration;
import java.util.List;

public final class KnowledgebaseHarness {
    public static final String PANEL_ORIGIN = "https://panel.example.com";
    public static final Duration UPLOAD_LIFETIME = Duration.ofHours(24);

    private final SqlTestDatabase database;
    private final JooqKnowledgebaseCategoryRepository categoryRows;
    private final JooqKnowledgebaseArticleRepository articleRows;
    private final ArticleMedia media;
    private final KnowledgebaseArticleService articles;

    private KnowledgebaseHarness(SqlTestDatabase database) {
        this.database = database;
        this.categoryRows = new JooqKnowledgebaseCategoryRepository(database.dsl(), database.insertIfAbsent());
        this.articleRows = new JooqKnowledgebaseArticleRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent());
        ObjectStorage storage = mock(ObjectStorage.class);
        when(storage.keyFromPublicUrl(any())).thenAnswer(call -> StoredObjectRoute.keyOf(call.getArgument(0)));
        PublicUrls publicUrls = mock(PublicUrls.class);
        when(publicUrls.publicOrigin()).thenReturn(HttpOrigin.requireExact(PANEL_ORIGIN));
        JooqStorageFileRepository files = new JooqStorageFileRepository(database.dsl(), database.dialect(), database.unitOfWork(),
            database.insertIfAbsent());
        this.media = new ArticleMedia(new StoredObjectUrlResolver(storage, publicUrls),
            new UploadAttachments(files, new UnattachedUploadProperties(UPLOAD_LIFETIME), database.clock()), articleRows,
            new JooqAttachedFileRepository(database.dsl(), database.childRows()));
        this.articles = new KnowledgebaseArticleService(articleRows, categoryRows, database.unitOfWork(), database.clock(),
            new StoredMediaLinks(storage), media);
    }

    public static KnowledgebaseHarness on(SqlTestDatabase database) {
        return new KnowledgebaseHarness(database);
    }

    public KnowledgebaseArticleService articles() {
        return articles;
    }

    public KnowledgebaseCategoryService categories(KnowledgebaseCategoryDeletionListener... listeners) {
        return new KnowledgebaseCategoryService(categoryRows, articleRows, media, List.of(listeners), database.unitOfWork(),
            database.clock());
    }

    public JooqKnowledgebaseCategoryRepository categoryRows() {
        return categoryRows;
    }

    public JooqKnowledgebaseArticleRepository articleRows() {
        return articleRows;
    }
}
