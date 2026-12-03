package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.data.Label;
import gg.modl.backend.settings.data.SettingsType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TicketLabelSettingsServiceTest {
    private static final String SETTINGS_TYPE = SettingsType.TICKET_LABELS.id();

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private TicketLabelSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        service = new TicketLabelSettingsService(kit.documents());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aValidListIsSavedAsSentAndNewLabelsGetAnId() {
        List<Label> saved = service.patchTicketLabelSettings(kit.server(), 0, List.of(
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

        List<Label> saved = service.patchTicketLabelSettings(kit.server(), 0, List.of(label("a", name, "#ef4444", null)))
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

    private void assertRefused(List<Label> labels, String code) {
        long version = kit.version(SETTINGS_TYPE);
        assertThatThrownBy(() -> service.patchTicketLabelSettings(kit.server(), version, labels))
            .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(refused.getMachineCode()).isEqualTo(code));
        assertThat(kit.version(SETTINGS_TYPE)).isEqualTo(version);
    }

    private static Label label(String id, String name, String color, String description) {
        return Label.builder().id(id).name(name).color(color).description(description).build();
    }
}
