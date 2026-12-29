package gg.modl.backend.hostedimport.mapping;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentMapperSlugTest {
    @TempDir
    Path directory;

    @Test
    void aSlugDerivedFromAFullLengthTitleFitsTheSlugColumn() throws IOException {
        ContentMapper mapper = mapper();
        String title = "a".repeat(TextLimits.limit(KNOWLEDGEBASE_ARTICLES.TITLE));

        String slug = slugOf(mapper.article(article("article-a", title, null)).orElseThrow());

        assertThat(slug.codePointCount(0, slug.length())).isLessThanOrEqualTo(TextLimits.limit(KNOWLEDGEBASE_ARTICLES.SLUG));
    }

    @Test
    void aRenamedSlugIsNeverOneAlreadyTaken() throws IOException {
        ContentMapper mapper = mapper();
        String firstSuffix = "rules-" + Long.toHexString(ImportedIds.hash64("article-c") & 0xffffffL);

        String a = slugOf(mapper.article(article("article-a", "Taken suffix", firstSuffix)).orElseThrow());
        String b = slugOf(mapper.article(article("article-b", "Rules", "rules")).orElseThrow());
        String c = slugOf(mapper.article(article("article-c", "Rules again", "rules")).orElseThrow());

        assertThat(a).isEqualTo(firstSuffix);
        assertThat(b).isEqualTo("rules");
        assertThat(c).startsWith("rules-").isNotEqualTo(firstSuffix);
    }

    @Test
    void aTitleWithoutLatinLettersFallsBackToTheIdAndAnUmlautKeepsItsLetter() throws IOException {
        ContentMapper mapper = mapper();

        KnowledgebaseArticle first = mapper.article(article("article-d", "\u4f60\u597d", null)).orElseThrow();
        KnowledgebaseArticle second = mapper.article(article("article-e", "\u4f60\u597d", null)).orElseThrow();
        KnowledgebaseArticle umlaut = mapper.article(article("article-f", "Regeln f\u00fcr alle", null)).orElseThrow();

        assertThat(slugOf(first)).isEqualTo(first.getId());
        assertThat(slugOf(second)).isEqualTo(second.getId());
        assertThat(slugOf(umlaut)).matches("regeln-fue?r-alle");
    }

    private ContentMapper mapper() throws IOException {
        return new ContentMapper(ImportTestContexts.context(ImportTestContexts.index(new HostedArchiveFixture(), directory)));
    }

    private static String slugOf(KnowledgebaseArticle article) {
        return article.getSlug();
    }

    private static ArchiveDocument article(String id, String title, @Nullable String slug) {
        Map<String, @Nullable Object> fields = new HashMap<>();
        fields.put("_id", id);
        fields.put("title", title);
        fields.put("slug", slug);
        fields.put("content", "");
        return ArchiveDocument.of(fields);
    }
}
