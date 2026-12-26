package gg.modl.backend.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SupportReportTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-22T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void theReportListsSectionsInOrderWithMarkersForProblems() {
        SupportReportService service = new SupportReportService(List.of(
            contributor(StatusItem.DATABASE_TYPE.ok("SQLite (built in)")),
            contributor(StatusItem.VERSION.ok("3.0.0"), StatusItem.SETUP.warning("unclaimed"))), CLOCK);

        assertThat(service.report().render()).isEqualTo("""
            modl support report
            Generated: 2026-11-22T12:00:00Z

            [Instance]
            Version: 3.0.0
            Setup: unclaimed (warning)

            [Database]
            Type: SQLite (built in)
            """);
    }

    @Test
    void aBrokenContributorShowsAsAProblemWithoutItsMessage() {
        StatusContributor broken = broken(StatusItem.EMAIL_DELIVERY);

        String report = new SupportReportService(List.of(broken), CLOCK).report().render();

        assertThat(report).contains("Delivery: could not be read (IllegalStateException) (problem)").doesNotContain("hunter2");
    }

    @Test
    void aBrokenContributorMarksExactlyItsOwnItems() {
        Set<StatusItem> storage = Set.of(StatusItem.STORAGE_BACKEND, StatusItem.STORAGE_USED, StatusItem.STORAGE_TRANSFER,
            StatusItem.DISK_FREE);
        SupportReportService service = new SupportReportService(List.of(
            broken(storage.toArray(StatusItem[]::new)), contributor(StatusItem.VOICE_STORAGE.ok("none"))), CLOCK);

        List<StatusFact> facts = service.report().facts();

        assertThat(facts).extracting(StatusFact::item).containsExactly(StatusItem.STORAGE_BACKEND, StatusItem.STORAGE_USED,
            StatusItem.STORAGE_TRANSFER, StatusItem.DISK_FREE, StatusItem.VOICE_STORAGE);
        assertThat(facts).filteredOn(fact -> storage.contains(fact.item()))
            .allMatch(fact -> fact.level() == StatusLevel.PROBLEM && fact.value().equals("could not be read (IllegalStateException)"));
        assertThat(facts.getLast()).isEqualTo(StatusItem.VOICE_STORAGE.ok("none"));
    }

    @Test
    void aLongValueSaysThatItWasCut() {
        assertThat(StatusItem.PANEL_URL.ok("a".repeat(200)).value()).isEqualTo("a".repeat(200));
        assertThat(StatusItem.PANEL_URL.ok("a".repeat(201)).value()).isEqualTo("a".repeat(197) + "...");
    }

    @Test
    void aCutNeverSplitsACharacter() {
        String crab = "\uD83E\uDD80";

        assertThat(StatusItem.PANEL_URL.ok(crab.repeat(200)).value()).isEqualTo(crab.repeat(200));
        assertThat(StatusItem.PANEL_URL.ok("a".repeat(196) + crab.repeat(5)).value()).isEqualTo("a".repeat(196) + crab + "...");
    }

    @Test
    void valuesCannotInjectExtraLines() {
        StatusFact fact = StatusItem.PANEL_URL.ok("https://panel.example.com\nAPI key: leaked");

        assertThat(fact.value()).doesNotContain("\n");
    }

    @Test
    void everyItemHasAUniqueStableKey() {
        Set<String> keys = Arrays.stream(StatusItem.values()).map(StatusItem::key).collect(Collectors.toSet());

        assertThat(keys).hasSize(StatusItem.values().length);
        assertThat(keys).allMatch(key -> key.matches("[a-z]+\\.[A-Za-z]+"));
    }

    @Test
    void everyItemKeyStartsWithTheIdOfItsSection() {
        assertThat(StatusItem.values()).allMatch(item -> item.key().startsWith(item.section().id() + "."));
    }

    private static StatusContributor broken(StatusItem... items) {
        return contributor(Set.of(items), () -> {
            throw new IllegalStateException("smtp://user:hunter2@mail.example.com refused");
        });
    }

    private static StatusContributor contributor(StatusFact... facts) {
        return contributor(Arrays.stream(facts).map(StatusFact::item).collect(Collectors.toSet()), () -> List.of(facts));
    }

    private static StatusContributor contributor(Set<StatusItem> items, Supplier<List<StatusFact>> facts) {
        return new StatusContributor() {
            @Override
            public Set<StatusItem> items() {
                return items;
            }

            @Override
            public List<StatusFact> facts() {
                return facts.get();
            }
        };
    }
}
