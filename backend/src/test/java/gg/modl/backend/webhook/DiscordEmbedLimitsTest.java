package gg.modl.backend.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DiscordEmbedLimitsTest {
    @Test
    void valuesAreCutToWhatDiscordAcceptsInsteadOfDroppingTheNotification() {
        String reason = "🚀".repeat(2000);

        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("x".repeat(300), "short",
            List.of(field("Reason", reason, false)));

        String value = embed.fields().getFirst().value();
        assertThat(value.codePointCount(0, value.length())).isEqualTo(1024);
        assertThat(value).endsWith("...");
        assertThat(embed.title()).hasSize(256);
        assertThat(embed.description()).isEqualTo("short");
    }

    @Test
    void theWholeEmbedStaysWithinDiscordsTotalAndTheCutIsVisible() {
        List<DiscordEmbedLimits.Field> fields = IntStream.range(0, 25)
            .mapToObj(index -> field("Field " + index, "v".repeat(1024), false))
            .toList();

        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("title", "d".repeat(4096), fields);
        DiscordEmbedLimits.Embed again = DiscordEmbedLimits.fit("title", "d".repeat(4096), fields);

        assertThat(embed.length()).isLessThanOrEqualTo(DiscordEmbedLimits.TOTAL);
        assertThat(embed).isEqualTo(again);
        assertThat(embed.fields()).hasSize(2);
        assertThat(embed.fields().getFirst().value()).hasSize(1024).doesNotEndWith("...");
        assertThat(embed.fields().getLast().value()).endsWith("...");
    }

    @Test
    void aSmallTotalBoundsTheTitleAndDescriptionToo() {
        List<DiscordEmbedLimits.Field> fields = List.of(field("Reason", "r".repeat(500), false));

        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("t".repeat(300), "d".repeat(4000), fields, 633);

        assertThat(embed.length()).isLessThanOrEqualTo(633);
        assertThat(embed.title()).hasSize(256);
        assertThat(embed.description()).hasSize(633 - 256).endsWith("...");
        assertThat(embed.fields()).isEmpty();
    }

    @Test
    void aDescriptionWithNoRoomBeyondTheEllipsisIsLeftOut() {
        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("t".repeat(10), "d".repeat(50), List.of(), 13);

        assertThat(embed.title()).hasSize(10);
        assertThat(embed.description()).isEmpty();
        assertThat(embed.length()).isLessThanOrEqualTo(13);
    }

    @Test
    void fieldsBeyondDiscordsCountMarkTheLastKeptFieldAndBlankValuesAreSkipped() {
        List<DiscordEmbedLimits.Field> fields = new ArrayList<>();
        fields.add(field("Empty", " ", false));
        fields.addAll(Collections.nCopies(30, field("Name", "value", true)));

        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("t", "d", fields);

        assertThat(embed.fields()).hasSize(25).noneMatch(field -> field.name().equals("Empty"));
        assertThat(embed.fields().getLast().value()).isEqualTo("va...");
        assertThat(embed.fields().getFirst().value()).isEqualTo("value");
    }

    @Test
    void aFieldWithoutANameGetsOneThatDiscordAccepts() {
        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("t", "d", List.of(field(" ", "value", false)));

        assertThat(embed.fields()).containsExactly(field("\u200B", "value", false));
        assertThat(embed.length()).isEqualTo("td".length() + 1 + "value".length());
    }

    @Test
    void aWholeFieldIsKeptUncutAtItsPlaceWhateverSurroundsIt() {
        DiscordEmbedLimits.Field link = new DiscordEmbedLimits.Field("Panel", "[Open](https://panel.example.com)", false, true);

        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("title", "d".repeat(4096),
            List.of(field("Reason", "r".repeat(1000), false), link, field("Issuer", "Alex", true)), 633);

        assertThat(embed.length()).isLessThanOrEqualTo(633);
        assertThat(embed.fields()).contains(link);
        assertThat(embed.description()).endsWith("...");

        DiscordEmbedLimits.Embed roomy = DiscordEmbedLimits.fit("title", "short",
            List.of(field("Reason", "r".repeat(1000), false), link, field("Issuer", "Alex", true)), 633);

        assertThat(roomy.length()).isLessThanOrEqualTo(633);
        assertThat(roomy.fields()).hasSize(2).last().isEqualTo(link);
        assertThat(roomy.fields().getFirst().value()).endsWith("...");
    }

    @Test
    void aWholeFieldKeepsItsPlaceAmongMoreFieldsThanDiscordAccepts() {
        DiscordEmbedLimits.Field link = new DiscordEmbedLimits.Field("Panel", "link", false, true);
        List<DiscordEmbedLimits.Field> fields = new ArrayList<>(Collections.nCopies(30, field("Name", "value", true)));
        fields.add(link);

        DiscordEmbedLimits.Embed embed = DiscordEmbedLimits.fit("t", "d", fields);

        assertThat(embed.fields()).hasSize(25).last().isEqualTo(link);
        assertThat(embed.fields().get(23).value()).isEqualTo("va...");
    }

    private static DiscordEmbedLimits.Field field(String name, String value, boolean inline) {
        return new DiscordEmbedLimits.Field(name, value, inline, false);
    }
}
