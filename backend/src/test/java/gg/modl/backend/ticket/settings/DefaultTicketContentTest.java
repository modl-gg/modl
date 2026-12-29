package gg.modl.backend.ticket.settings;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ticket.settings.QuickResponseSettings.Action;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormSection;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class DefaultTicketContentTest {
    private static final String POSITION_FIELD = "Position";

    private final TicketFormSettings forms = DefaultTicketForms.create();
    private final List<Action> applicationReplies = DefaultQuickResponses.create().getCategories().stream()
        .filter(category -> category.getTicketTypes().equals(List.of("application")))
        .flatMap(category -> category.getActions().stream())
        .toList();

    @Test
    void theBugFormAsksForTheBugFirst() {
        assertThat(forms.getBug().getFields().stream().sorted(Comparator.comparingInt(FormField::getOrder)))
            .extracting(FormField::getLabel)
            .containsExactly("Bug", "Environment", "Steps to reproduce", "Anything else", "Attachments");
    }

    @Test
    void everyFieldHasItsOwnPlaceInASectionOfItsForm() {
        for (TicketForm form : List.of(forms.getBug(), forms.getSupport(), forms.getApplication())) {
            List<String> sections = form.getSections().stream().map(FormSection::getId).toList();
            Map<String, List<Integer>> ordersBySection = form.getFields().stream().collect(Collectors.groupingBy(
                FormField::getSectionId, Collectors.mapping(FormField::getOrder, Collectors.toList())));

            assertThat(ordersBySection).containsOnlyKeys(sections);
            assertThat(ordersBySection.values()).allSatisfy(orders -> assertThat(orders).doesNotHaveDuplicates());
            assertThat(form.getSections()).extracting(FormSection::getOrder).doesNotHaveDuplicates();
        }
    }

    @Test
    void everyOfferedPositionHasItsQuestionsAndExactlyOneAcceptReply() {
        FormField position = forms.getApplication().getFields().stream()
            .filter(field -> POSITION_FIELD.equals(field.getLabel())).findFirst().orElseThrow();

        assertThat(position.getOptions()).containsExactly("Moderator", "Builder", "Developer", "Media");
        assertThat(position.getOptionSectionMapping()).containsOnlyKeys(position.getOptions());
        assertThat(applicationReplies.stream().filter(reply -> reply.getId().startsWith("accept_")))
            .extracting(Action::getName)
            .containsExactlyElementsOf(position.getOptions().stream().map(option -> "Accept as " + option.toLowerCase(Locale.ROOT)).toList());
        assertThat(forms.getApplication().getSections().stream().skip(1)).allSatisfy(section -> {
            assertThat(position.getOptionSectionMapping()).containsEntry(section.getTitle(), section.getId());
            assertThat(section.isHideByDefault()).isTrue();
        });
    }

    @Test
    void repliesAreNumberedInTheOrderTheyAreListed() {
        assertThat(applicationReplies).extracting(Action::getOrder).containsExactlyElementsOf(
            Stream.iterate(1, order -> order + 1).limit(applicationReplies.size()).toList());
    }

    @Test
    void everyDefaultLabelHasItsOwnId() {
        assertThat(DefaultTicketLabels.create().getLabels()).hasSize(5).extracting(Label::getId).doesNotHaveDuplicates();
    }
}
