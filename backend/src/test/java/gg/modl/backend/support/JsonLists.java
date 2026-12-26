package gg.modl.backend.support;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.stream.StreamSupport;

public final class JsonLists {
    private JsonLists() {
    }

    public static List<JsonObject> listed(HttpResponse<String> response, String field) {
        JsonHelper.assertStatus(response, 200);
        return objects(JsonHelper.parseObject(response.body()), field);
    }

    public static List<JsonObject> objects(JsonObject parent, String field) {
        JsonArray array = parent.getAsJsonArray(field);
        assertNotNull(array, () -> "The answer has no list " + field);
        return StreamSupport.stream(array.spliterator(), false).map(JsonElement::getAsJsonObject).toList();
    }

    public static List<String> texts(List<JsonObject> objects, String field) {
        return objects.stream().filter(object -> object.has(field)).map(object -> object.get(field).getAsString()).toList();
    }

    public static JsonObject named(List<JsonObject> objects, String field, String value) {
        return objects.stream()
            .filter(object -> object.has(field) && value.equals(object.get(field).getAsString()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No entry has " + field + " " + value));
    }
}
