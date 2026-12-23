package gg.modl.backend.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.model.AiOutputSchema;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ModerationSchemaTest {

    @Test
    void theSchemaIsStrictAndEnumeratesTheOfferedTypes() {
        AiOutputSchema schema = ModerationSchema.forTypes(List.of("6", "7"));

        assertThat(schema.name()).isEqualTo("report_moderation");
        assertThat(schema.schema()).containsEntry("type", "object").containsEntry("additionalProperties", false);
        assertThat(schema.schema().get("required")).isEqualTo(ModerationSchema.FIELDS);
        Map<?, ?> properties = (Map<?, ?>) schema.schema().get("properties");
        assertThat(properties.keySet().stream().map(String::valueOf).toList()).containsExactlyElementsOf(ModerationSchema.FIELDS);
        assertThat(((Map<?, ?>) properties.get("punishmentTypeId")).get("enum")).isEqualTo(List.of("6", "7", "none"));
    }

    @Test
    void quotesAreAStrictListOfRefsAndTexts() {
        Map<?, ?> properties = (Map<?, ?>) ModerationSchema.forTypes(List.of("6")).schema().get("properties");
        Map<?, ?> quotes = (Map<?, ?>) properties.get("quotes");
        Map<?, ?> item = (Map<?, ?>) quotes.get("items");

        assertThat(quotes.get("type")).isEqualTo("array");
        assertThat(item.get("type")).isEqualTo("object");
        assertThat(item.get("additionalProperties")).isEqualTo(false);
        assertThat(item.get("required")).isEqualTo(List.of("ref", "text"));
    }

    @Test
    void theSchemaAvoidsKeywordsThatStrictProvidersReject() {
        String json = JsonMapper.shared().writeValueAsString(ModerationSchema.forTypes(List.of("6")).schema());

        assertThat(json).doesNotContain("anyOf", "oneOf", "allOf", "nullable", "minimum", "maximum", "minLength", "maxLength",
            "pattern", "format", "$ref", "\"null\"", "minItems", "maxItems");
    }
}
