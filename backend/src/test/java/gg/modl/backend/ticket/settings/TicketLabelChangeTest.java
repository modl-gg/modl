package gg.modl.backend.ticket.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TicketLabelChangeTest {
    @Test
    void aLabelThatIsGoneIsRemoved() {
        TicketLabelChange change = TicketLabelChange.between(
            List.of(label("1", "duplicate"), label("2", "bug")), List.of(label("2", "bug")));

        assertThat(change.removed()).containsExactly("duplicate");
        assertThat(change.renamed()).isEmpty();
    }

    @Test
    void aLabelThatKeepsItsIdUnderAnotherNameIsRenamed() {
        TicketLabelChange change = TicketLabelChange.between(
            List.of(label("1", "bug"), label("2", "question")), List.of(label("1", "issue"), label("2", "question")));

        assertThat(change.renamed()).isEqualTo(Map.of("bug", "issue"));
        assertThat(change.removed()).isEmpty();
    }

    @Test
    void swappedAndChainedNamesAreAllRenamed() {
        TicketLabelChange change = TicketLabelChange.between(
            List.of(label("1", "a"), label("2", "b"), label("3", "c")),
            List.of(label("1", "b"), label("2", "a"), label("3", "d")));

        assertThat(change.renamed()).isEqualTo(Map.of("a", "b", "b", "a", "c", "d"));
        assertThat(change.removed()).isEmpty();
    }

    @Test
    void aNameThatAnotherLabelStillCarriesStaysOnTickets() {
        TicketLabelChange change = TicketLabelChange.between(
            List.of(label("1", "bug"), label("2", "question")), List.of(label("derived", "bug"), label("2", "question")));

        assertThat(change.isEmpty()).isTrue();
    }

    @Test
    void anUnchangedListChangesNothing() {
        List<Label> labels = List.of(label("1", "bug"), label("2", "question"));

        assertThat(TicketLabelChange.between(labels, labels).isEmpty()).isTrue();
        assertThat(TicketLabelChange.between(List.of(), List.of(label("1", "bug"))).removed()).isEqualTo(Set.of());
    }

    private static Label label(String id, String name) {
        return Label.builder().id(id).name(name).color("#6b7280").build();
    }
}
