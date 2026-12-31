package gg.modl.backend.theme.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.theme.data.CustomStylesheet;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomCssServiceTest {
    private static final String OWNER = "owner@example.com";
    private static final String CSS = "[data-modl=\"card\"] { border-radius: 0; }";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private CustomCssService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new CustomCssService(kit.documents(), kit.unitOfWork(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void nothingIsPublishedUntilStylesAreSaved() {
        assertThat(service.published().revision()).isEmpty();
    }

    @Test
    void savedStylesArePublishedUnderTheirVersionAndAudited() {
        service.change(kit.server(), OWNER, 0, CSS, Optional.of(true));

        assertThat(service.published().revision()).hasSize(16).isEqualTo(new CustomStylesheet(CSS, true).revision());
        assertThat(new CustomCssService(kit.documents(), kit.unitOfWork(), audits.auditor()).versioned().data().css()).isEqualTo(CSS);
        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(OWNER, "Changed the custom CSS of the public site (" + CSS.length() + " bytes)"));
    }

    @Test
    void clearingTheStylesUnpublishesThemAndIsAudited() {
        long version = service.change(kit.server(), OWNER, 0, CSS, Optional.of(true)).version();

        service.change(kit.server(), OWNER, version, "", Optional.of(true));

        assertThat(service.published().revision()).isEmpty();
        assertThat(audits.descriptions()).hasSize(2).last().isEqualTo("Removed the custom CSS of the public site");
    }

    @Test
    void savingTheSameStylesAgainKeepsTheVersionAndIsNotAuditedTwice() {
        long version = service.change(kit.server(), OWNER, 0, CSS, Optional.of(true)).version();

        assertThat(service.change(kit.server(), OWNER, version, CSS, Optional.of(true)).version()).isEqualTo(version);
        assertThat(audits.entries()).hasSize(1);
    }

    @Test
    void rejectedStylesKeepTheStoredOnes() {
        long version = service.change(kit.server(), OWNER, 0, CSS, Optional.of(true)).version();

        assertThatThrownBy(() -> service.change(kit.server(), OWNER, version, "@import url(x.css);", Optional.of(true)))
            .isInstanceOf(ValidationException.class);
        assertThat(service.versioned().data().css()).isEqualTo(CSS);
        assertThat(audits.descriptions()).doesNotContain("Removed the custom CSS of the public site");
    }

    @Test
    void turnedOffStylesAreKeptButNotPublished() {
        long version = service.change(kit.server(), OWNER, 0, CSS, Optional.of(true)).version();

        long turnedOff = service.change(kit.server(), OWNER, version, CSS, Optional.of(false)).version();
        assertThat(service.published().revision()).isEmpty();
        assertThat(service.published().stylesheet().bytes()).isEmpty();
        assertThat(service.versioned().data()).isEqualTo(new CustomStylesheet(CSS, false));
        assertThat(audits.descriptions()).hasSize(2).last().isEqualTo("Turned off the custom CSS of the public site");

        service.change(kit.server(), OWNER, turnedOff, CSS, Optional.of(true));
        assertThat(service.published().revision()).isEqualTo(new CustomStylesheet(CSS, true).revision());
        assertThat(audits.descriptions()).hasSize(3).last().isEqualTo("Turned on the custom CSS of the public site");
    }

    @Test
    void aSaveThatDoesNotMentionTheSwitchLeavesItAlone() {
        long version = service.change(kit.server(), OWNER, 0, CSS, Optional.of(false)).version();

        service.change(kit.server(), OWNER, version, CSS + " ", Optional.empty());

        assertThat(service.versioned().data()).isEqualTo(new CustomStylesheet(CSS + " ", false));
        assertThat(service.published().revision()).isEmpty();
    }

    @Test
    void stylesSavedBeforeTheSwitchExistedStayOn() {
        CustomStylesheet stored = SettingsCodec.withDefaults(CustomStylesheet.class, () -> CustomStylesheet.EMPTY).decode(Map.of("css", CSS));

        assertThat(stored).isEqualTo(new CustomStylesheet(CSS, true));
    }
}
