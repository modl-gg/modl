package gg.modl.backend.knowledgebase.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleSummary;
import gg.modl.proto.modl.v1.KnowledgebaseArticleStubResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

class KnowledgebaseProtoMapperTest {
    private static final KnowledgebaseArticleSummary ARTICLE =
        new KnowledgebaseArticleSummary("a1", "c1", "Server rules", "server-rules", 3, true);
    private static final KnowledgebaseArticleStubResponse PUBLIC_STUB = KnowledgebaseArticleStubResponse.newBuilder()
        .setId("a1").setTitle("Server rules").setSlug("server-rules").setOrdinal(3).build();

    private final KnowledgebaseProtoMapper mapper = new KnowledgebaseProtoMapper();
    private final KnowledgebaseCategory category =
        KnowledgebaseCategory.builder().id("c1").name("Rules").slug("rules").isVisible(true).build();

    @Test
    void thePanelListAnswersStubsWithTheirCategoryAndVisibility() {
        assertThat(mapper.toPanelCategoriesResponse(List.of(category), listed -> List.of(ARTICLE)).getCategories(0).getArticleStubsList())
            .containsExactly(PUBLIC_STUB.toBuilder().setCategoryId("c1").setIsVisible(true).build());
    }

    @Test
    void thePublicListAndTheSearchAnswerStubsWithoutStaffFields() {
        assertThat(mapper.toPublicCategoriesResponse(List.of(category), listed -> List.of(ARTICLE)).getCategories(0).getArticlesList())
            .containsExactly(PUBLIC_STUB);
        assertThat(mapper.toSearchResponse(List.of(ARTICLE)).getResultsList()).containsExactly(PUBLIC_STUB);
    }
}
