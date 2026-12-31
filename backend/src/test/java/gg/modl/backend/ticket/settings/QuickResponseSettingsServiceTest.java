package gg.modl.backend.ticket.settings;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.settings.QuickResponseSettings.Category;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuickResponseSettingsServiceTest {
    private static final String ACTOR = "staff@example.com";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private QuickResponseSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new QuickResponseSettingsService(kit.documents(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void onlyAChangedListIsRecorded() {
        VersionedSettings<QuickResponseSettings> saved = service.patchQuickResponseSettings(kit.server(), ACTOR, 0, categories("Greetings"));
        service.patchQuickResponseSettings(kit.server(), ACTOR, saved.version(), categories("Greetings"));

        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(ACTOR, "Changed the quick responses: categories"));
    }

    @Test
    void aStoredReplyOverTheLimitIsShortened() {
        QuickResponseSettings.Action action = QuickResponseSettings.Action.builder().id("a").name("Long").message("x".repeat(9_000)).build();
        Category category = Category.builder().id("greetings").name("Greetings").actions(new ArrayList<>(List.of(action))).build();
        service.patchQuickResponseSettings(kit.server(), ACTOR, 0, new UpdateQuickResponsesRequest(new ArrayList<>(List.of(category))));

        String message = service.getQuickResponseSettingsState(kit.server()).data().getCategories().getFirst().getActions().getFirst().getMessage();

        assertThat(message).hasSize(TicketInputLimits.MAX_MESSAGE_CHARACTERS);
    }

    private static UpdateQuickResponsesRequest categories(String name) {
        return new UpdateQuickResponsesRequest(new ArrayList<>(List.of(Category.builder().id("greetings").name(name).build())));
    }
}
