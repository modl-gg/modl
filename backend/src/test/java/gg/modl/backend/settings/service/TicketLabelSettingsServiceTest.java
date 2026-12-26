package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.settings.data.Label;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.service.TicketPanelInvalidation;
import gg.modl.proto.modl.v1.PanelResource;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TicketLabelSettingsServiceTest {
    private static final String ACTOR = "owner@example.com";
    private static final String SETTINGS_TYPE = SettingsType.TICKET_LABELS.id();

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private JooqTicketRepository tickets;
    private RealtimeEventPublisher realtime;
    private CommittedAudits audits;
    private TicketLabelSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        SqlTestDatabase database = kit.database();
        tickets = new JooqTicketRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent(), database.childRows(),
            database.jsonColumns());
        realtime = mock(RealtimeEventPublisher.class);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new TicketLabelSettingsService(kit.documents(), tickets,
            new TicketPanelInvalidation(database.unitOfWork(), realtime), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void theStoredLabelLimitsComeFromTheRequestRules() {
        assertThat(TicketLabelSettingsService.MAX_LABELS).isEqualTo(100);
        assertThat(TicketLabelSettingsService.MAX_LABEL_ID_LENGTH).isEqualTo(64);
        assertThat(TicketLabelSettingsService.MAX_LABEL_NAME_LENGTH).isEqualTo(64);
        assertThat(TicketLabelSettingsService.MAX_LABEL_DESCRIPTION_LENGTH).isEqualTo(512);
    }

    @Test
    void onlyAChangedListIsRecorded() {
        List<Label> labels = List.of(label("bug", "bug", "#ef4444", null));
        service.patchTicketLabelSettings(kit.server(), ACTOR, 0, labels);
        service.patchTicketLabelSettings(kit.server(), ACTOR, kit.version(SETTINGS_TYPE), labels);
        service.patchTicketLabelSettings(kit.server(), ACTOR, kit.version(SETTINGS_TYPE), null);

        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(ACTOR, "Changed the ticket labels"));
    }

    @Test
    void aValidListIsSavedAsSentAndNewLabelsGetAnId() {
        List<Label> saved = service.patchTicketLabelSettings(kit.server(), ACTOR, 0, List.of(
            label("bug", " Bug ", "#EF4444", "Something is broken"),
            label("", "Question", "#3b82f6", ""))).data().getLabels();

        assertThat(saved).extracting(Label::getName).containsExactly("Bug", "Question");
        assertThat(saved.getFirst().getId()).isEqualTo("bug");
        assertThat(saved.getFirst().getColor()).isEqualTo("#ef4444");
        assertThat(saved.getFirst().getDescription()).isEqualTo("Something is broken");
        assertThat(saved.get(1).getId()).isNotBlank();
        assertThat(saved.get(1).getDescription()).isNull();
        assertThat(service.getTicketLabelSettings(kit.server()).getLabels()).isEqualTo(saved);
    }

    @Test
    void aDuplicateNameInAnyCaseIsRefusedAndNothingIsStored() {
        assertRefused(List.of(label("a", "Bug", "#ef4444", null), label("b", "bUG", "#3b82f6", null)),
            TicketLabelSettingsService.LABEL_DUPLICATE);
    }

    @Test
    void twoLabelsWithTheSameIdAreRefusedAndNothingIsStored() {
        assertRefused(List.of(label("a", "Bug", "#ef4444", null), label("a", "Other", "#ef4444", null)),
            TicketLabelSettingsService.LABEL_INVALID);
    }

    @Test
    void aNameOfSixtyFourEmojiIsKeptWhole() {
        String name = "🎮".repeat(64);

        List<Label> saved = service.patchTicketLabelSettings(kit.server(), ACTOR, 0, List.of(label("a", name, "#ef4444", null)))
            .data().getLabels();

        assertThat(saved.getFirst().getName()).isEqualTo(name);
    }

    @Test
    void storedLabelsWithoutOrWithSharedIdsReadWithTheSameIdsEveryTime() {
        List<Map<String, Object>> stored = new ArrayList<>();
        stored.add(Map.of("name", "Bug", "color", "#ef4444"));
        stored.add(Map.of("id", "shared", "name", "Question", "color", "#3b82f6"));
        stored.add(Map.of("id", "shared", "name", "Feedback", "color", "#22c55e"));
        stored.add(Map.of("id", " ", "name", "Other", "color", "not-a-color"));
        kit.store(SETTINGS_TYPE, Map.of("labels", stored));

        List<Label> first = service.getTicketLabelSettings(kit.server()).getLabels();
        List<Label> second = service.getTicketLabelSettings(kit.server()).getLabels();

        assertThat(first).isEqualTo(second);
        assertThat(first).extracting(Label::getId).doesNotHaveDuplicates().doesNotContain("", " ");
        assertThat(first.get(1).getId()).isEqualTo("shared");
        assertThat(first.get(3).getColor()).isEqualTo("#6b7280");
    }

    @Test
    void deletingALabelTakesItOffTicketsAndRenamingOneRenamesItThere() {
        service.patchTicketLabelSettings(kit.server(), ACTOR, 0, List.of(
            label("dup", "duplicate", "#6b7280", null), label("bug", "bug", "#ef4444", null)));
        insertTickets(
            TicketHarness.ticket("SUPPORT-1").tags(List.of("duplicate", "bug", "report")),
            TicketHarness.ticket("SUPPORT-2").tags(List.of("duplicate")));

        service.patchTicketLabelSettings(kit.server(), ACTOR, kit.version(SETTINGS_TYPE), List.of(label("bug", "issue", "#ef4444", null)));

        assertThat(tagsOf("SUPPORT-1")).containsExactly("issue", "report");
        assertThat(tagsOf("SUPPORT-2")).isEmpty();
        verify(realtime).invalidatePanel(kit.server(), PanelResource.PANEL_RESOURCE_TICKETS);
    }

    @Test
    void aLabelChangeThatRetiresNoTagLeavesTicketViewsAlone() {
        service.patchTicketLabelSettings(kit.server(), ACTOR, 0, List.of(label("bug", "bug", "#ef4444", null)));
        service.patchTicketLabelSettings(kit.server(), ACTOR, kit.version(SETTINGS_TYPE), List.of(label("bug", "bug", "#3b82f6", null)));

        verifyNoInteractions(realtime);
    }

    @Test
    void aRefusedLabelListLeavesTicketsAlone() {
        service.patchTicketLabelSettings(kit.server(), ACTOR, 0, List.of(label("dup", "duplicate", "#6b7280", null)));
        insertTickets(TicketHarness.ticket("SUPPORT-1").tags(List.of("duplicate")));

        assertRefused(List.of(label("a", "Bug", "#ef4444", null), label("b", "bug", "#3b82f6", null)),
            TicketLabelSettingsService.LABEL_DUPLICATE);

        assertThat(tagsOf("SUPPORT-1")).containsExactly("duplicate");
    }

    private void insertTickets(Ticket.TicketBuilder... builders) {
        kit.unitOfWork().write(() -> {
            for (Ticket.TicketBuilder builder : builders) {
                tickets.insertIfAbsent(builder.build());
            }
        });
    }

    private List<String> tagsOf(String id) {
        return tickets.findById(id).orElseThrow().getTags();
    }

    private void assertRefused(List<Label> labels, String code) {
        long version = kit.version(SETTINGS_TYPE);
        assertThatThrownBy(() -> service.patchTicketLabelSettings(kit.server(), ACTOR, version, labels))
            .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(refused.getMachineCode()).isEqualTo(code));
        assertThat(kit.version(SETTINGS_TYPE)).isEqualTo(version);
    }

    private static Label label(String id, String name, String color, String description) {
        return Label.builder().id(id).name(name).color(color).description(description).build();
    }
}
