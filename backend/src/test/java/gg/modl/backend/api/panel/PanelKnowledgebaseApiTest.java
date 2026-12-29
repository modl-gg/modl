package gg.modl.backend.api.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.JsonLists;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelKnowledgebaseApiTest {
    private static final String CATEGORIES = "/v1/panel/knowledgebase/categories";

    static ApiClient api;

    private final List<String> created = new ArrayList<>();

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @AfterEach
    void deleteCategories() throws Exception {
        for (String id : created) {
            JsonHelper.assertStatus(api.panelDelete(CATEGORIES + "/" + id), 200);
        }
    }

    @Test
    void theListShowsACategory() throws Exception {
        String id = category("API Test Listed");

        assertThat(JsonLists.texts(categories(), "id")).contains(id);
    }

    @Test
    void aDeletedCategoryIsGone() throws Exception {
        String id = category("API Test Deleted");

        JsonHelper.assertStatus(api.panelDelete(CATEGORIES + "/" + id), 200);
        created.remove(id);

        assertThat(JsonLists.texts(categories(), "id")).isNotEmpty().doesNotContain(id);
    }

    @Test
    void aCategoryUpdateStoresTheNewNameAndDescription() throws Exception {
        String id = category("API Test Before");

        JsonHelper.assertStatus(api.panelPut(CATEGORIES + "/" + id,
            Map.of("name", "API Test After", "description", "Updated by test")), 200);

        JsonObject stored = JsonLists.named(categories(), "id", id);
        assertEquals("API Test After", stored.get("name").getAsString());
        assertEquals("Updated by test", stored.get("description").getAsString());
    }

    @Test
    void categoriesKeepTheOrderTheyAreGiven() throws Exception {
        List<String> original = JsonLists.texts(categories(), "id");
        assertThat(original).hasSizeGreaterThan(1);
        try {
            JsonHelper.assertStatus(api.panelPut(CATEGORIES + "/reorder", Map.of("ids", original.reversed())), 200);

            assertEquals(original.reversed(), JsonLists.texts(categories(), "id"));
        } finally {
            JsonHelper.assertStatus(api.panelPut(CATEGORIES + "/reorder", Map.of("ids", original)), 200);
        }
        assertEquals(original, JsonLists.texts(categories(), "id"));
    }

    @Test
    void theListOfACategoryShowsItsArticles() throws Exception {
        String categoryId = category("API Test Articles");
        String articleId = article(categoryId, "API Test Article");

        assertThat(JsonLists.texts(articles(categoryId), "id")).containsExactly(articleId);
    }

    @Test
    void anArticleIsReadWithItsContent() throws Exception {
        String categoryId = category("API Test Get Article");
        String articleId = article(categoryId, "API Test Get");

        var response = api.panelGet(CATEGORIES + "/" + categoryId + "/articles/" + articleId);

        JsonHelper.assertStatus(response, 200);
        JsonObject article = JsonHelper.parseObject(response.body());
        assertEquals("API Test Get", article.get("title").getAsString());
        assertEquals("Original content", article.get("content").getAsString());
        assertTrue(article.get("isVisible").getAsBoolean());
    }

    @Test
    void anArticleUpdateStoresTheNewTitleAndContent() throws Exception {
        String categoryId = category("API Test Update Article");
        String articleId = article(categoryId, "API Test Article Before");
        String path = CATEGORIES + "/" + categoryId + "/articles/" + articleId;

        JsonHelper.assertStatus(api.panelPut(path, Map.of("title", "API Test Article After", "content", "Updated content")), 200);

        JsonObject stored = JsonHelper.parseObject(api.panelGet(path).body());
        assertEquals("API Test Article After", stored.get("title").getAsString());
        assertEquals("Updated content", stored.get("content").getAsString());
    }

    @Test
    void aDeletedArticleIsGone() throws Exception {
        String categoryId = category("API Test Delete Article");
        String path = CATEGORIES + "/" + categoryId + "/articles/" + article(categoryId, "API Test Deleted Article");

        JsonHelper.assertStatus(api.panelDelete(path), 200);

        JsonHelper.assertStatus(api.panelGet(path), 404);
        assertThat(articles(categoryId)).isEmpty();
    }

    @Test
    void articlesKeepTheOrderTheyAreGiven() throws Exception {
        String categoryId = category("API Test Reorder");
        String first = article(categoryId, "First");
        String second = article(categoryId, "Second");
        assertEquals(List.of(first, second), JsonLists.texts(articles(categoryId), "id"));

        JsonHelper.assertStatus(api.panelPut(CATEGORIES + "/" + categoryId + "/articles/reorder",
            Map.of("ids", List.of(second, first))), 200);

        assertEquals(List.of(second, first), JsonLists.texts(articles(categoryId), "id"));
    }

    private String category(String name) throws Exception {
        String id = JsonHelper.createdId(api.panelPost(CATEGORIES,
            Map.of("name", name, "description", "Created by automated test")));
        created.add(id);
        return id;
    }

    private static List<JsonObject> categories() throws Exception {
        return JsonLists.listed(api.panelGet(CATEGORIES), "categories");
    }

    private static String article(String categoryId, String title) throws Exception {
        return JsonHelper.createdId(api.panelPost(CATEGORIES + "/" + categoryId + "/articles",
            Map.of("title", title, "content", "Original content", "isVisible", true)));
    }

    private static List<JsonObject> articles(String categoryId) throws Exception {
        return JsonLists.listed(api.panelGet(CATEGORIES + "/" + categoryId + "/articles"), "articles");
    }
}
