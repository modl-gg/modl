package gg.modl.backend.public_api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PublicKnowledgebaseApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void getCategories() throws Exception {
        var response = api.publicGet("/v1/public/knowledgebase/categories");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getArticleByIdOrSlug() throws Exception {
        // Try with a nonexistent slug
        var response = api.publicGet("/v1/public/knowledgebase/articles/nonexistent-slug");
        assertEquals(404, response.statusCode());
        assertEquals("KNOWLEDGEBASE_ARTICLE_NOT_FOUND",
            JsonHelper.parseObject(response.body()).get("code").getAsString());
    }

    @Test
    void searchArticles() throws Exception {
        var response = api.publicGet("/v1/public/knowledgebase/search?q=test");
        JsonHelper.assertStatus(response, 200);
    }
}

