package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.data.QuickResponseSettings;
import gg.modl.backend.settings.data.QuickResponseSettings.Category;
import gg.modl.backend.settings.dto.request.UpdateQuickResponsesRequest;
import gg.modl.backend.support.CommittedAudits;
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

    private static UpdateQuickResponsesRequest categories(String name) {
        return new UpdateQuickResponsesRequest(new ArrayList<>(List.of(Category.builder().id("greetings").name(name).build())));
    }
}
