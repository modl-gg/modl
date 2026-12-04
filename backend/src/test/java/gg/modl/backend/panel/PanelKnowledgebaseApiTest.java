package gg.modl.backend.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelKnowledgebaseApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    // ── Categories ──

    @Test
    void listCategories() throws Exception {
        var response = api.panelGet("/v1/panel/knowledgebase/categories");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void createAndDeleteCategory() throws Exception {
        var createResponse = api.panelPost("/v1/panel/knowledgebase/categories", Map.of(
            "name", "API Test Category " + System.currentTimeMillis(),
            "description", "Created by automated test"
        ));
        String categoryId = JsonHelper.createdId(createResponse);

        if (TestDatabase.isAvailable()) {
            var dbCategory = TestDatabase.getInstance().findKbCategoryById(categoryId);
            assertNotNull(dbCategory, "KB category should exist in DB after creation");
        }

        var deleteResponse = api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId);
        JsonHelper.assertStatus(deleteResponse, 200);

        if (TestDatabase.isAvailable()) {
            var dbCategory = TestDatabase.getInstance().findKbCategoryById(categoryId);
            assertNull(dbCategory, "KB category should not exist in DB after deletion");
        }
    }

    @Test
    void updateCategory() throws Exception {
        var createResponse = api.panelPost("/v1/panel/knowledgebase/categories", Map.of(
            "name", "API Test Update " + System.currentTimeMillis()
        ));
        String categoryId = JsonHelper.createdId(createResponse);

        var updateResponse = api.panelPut("/v1/panel/knowledgebase/categories/" + categoryId, Map.of(
            "name", "API Test Updated " + System.currentTimeMillis(),
            "description", "Updated by test"
        ));
        JsonHelper.assertStatus(updateResponse, 200);

        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId);
    }

    @Test
    void reorderCategories() throws Exception {
        var listResponse = api.panelGet("/v1/panel/knowledgebase/categories");
        var arr = JsonHelper.parseArrayField(listResponse.body(), "categories");
        assertTrue(arr.size() >= 2, "The fixture must provide at least 2 entries");

        List<String> ids = new ArrayList<>();
        arr.forEach(c -> ids.add(c.getAsJsonObject().get("id").getAsString()));

        var response = api.panelPut("/v1/panel/knowledgebase/categories/reorder", Map.of("ids", ids));
        JsonHelper.assertStatus(response, 200);
    }

    // ── Articles ──

    @Test
    void createAndDeleteArticle() throws Exception {
        var catResponse = api.panelPost("/v1/panel/knowledgebase/categories", Map.of(
            "name", "API Test Article Cat " + System.currentTimeMillis()
        ));
        String categoryId = JsonHelper.createdId(catResponse);

        var articleResponse = api.panelPost("/v1/panel/knowledgebase/categories/" + categoryId + "/articles", Map.of(
            "title", "API Test Article " + System.currentTimeMillis(),
            "content", "This is test content.",
            "isVisible", true
        ));
        String articleId = JsonHelper.createdId(articleResponse);

        if (TestDatabase.isAvailable()) {
            var dbArticle = TestDatabase.getInstance().findKbArticleById(articleId);
            assertNotNull(dbArticle, "KB article should exist in DB after creation");
        }

        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + articleId);

        if (TestDatabase.isAvailable()) {
            var dbArticle = TestDatabase.getInstance().findKbArticleById(articleId);
            assertNull(dbArticle, "KB article should not exist in DB after deletion");
        }
        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId);
    }

    @Test
    void listArticles() throws Exception {
        var listResponse = api.panelGet("/v1/panel/knowledgebase/categories");
        var arr = JsonHelper.parseArrayField(listResponse.body(), "categories");
        assertFalse(arr.isEmpty(), "The fixture must provide arr");

        String categoryId = arr.get(0).getAsJsonObject().get("id").getAsString();

        var response = api.panelGet("/v1/panel/knowledgebase/categories/" + categoryId + "/articles");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getArticleById() throws Exception {
        var catResponse = api.panelPost("/v1/panel/knowledgebase/categories", Map.of(
            "name", "API Test Get Article " + System.currentTimeMillis()
        ));
        String categoryId = JsonHelper.createdId(catResponse);

        var articleResponse = api.panelPost("/v1/panel/knowledgebase/categories/" + categoryId + "/articles", Map.of(
            "title", "API Test Get " + System.currentTimeMillis(),
            "content", "Test content for get."
        ));
        String articleId = JsonHelper.createdId(articleResponse);

        var response = api.panelGet("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + articleId);
        JsonHelper.assertStatus(response, 200);
        assertEquals(articleId, JsonHelper.parseObject(response.body()).get("id").getAsString());

        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + articleId);
        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId);
    }

    @Test
    void updateArticle() throws Exception {
        var catResponse = api.panelPost("/v1/panel/knowledgebase/categories", Map.of(
            "name", "API Test Update Article " + System.currentTimeMillis()
        ));
        String categoryId = JsonHelper.createdId(catResponse);

        var articleResponse = api.panelPost("/v1/panel/knowledgebase/categories/" + categoryId + "/articles", Map.of(
            "title", "API Test Article Update",
            "content", "Original content"
        ));
        String articleId = JsonHelper.createdId(articleResponse);

        var response = api.panelPut("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + articleId, Map.of(
            "title", "API Test Article Updated",
            "content", "Updated content"
        ));
        JsonHelper.assertStatus(response, 200);

        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + articleId);
        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId);
    }

    @Test
    void reorderArticles() throws Exception {
        var catResponse = api.panelPost("/v1/panel/knowledgebase/categories", Map.of(
            "name", "API Test Reorder " + System.currentTimeMillis()
        ));
        String categoryId = JsonHelper.createdId(catResponse);

        String id1 = JsonHelper.createdId(api.panelPost("/v1/panel/knowledgebase/categories/" + categoryId + "/articles", Map.of("title", "Art 1", "content", "c1")));
        String id2 = JsonHelper.createdId(api.panelPost("/v1/panel/knowledgebase/categories/" + categoryId + "/articles", Map.of("title", "Art 2", "content", "c2")));

        var response = api.panelPut("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/reorder",
            Map.of("ids", List.of(id2, id1)));
        JsonHelper.assertStatus(response, 200);

        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + id1);
        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId + "/articles/" + id2);
        api.panelDelete("/v1/panel/knowledgebase/categories/" + categoryId);
    }
}

