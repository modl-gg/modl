package gg.modl.backend.infrastructure.filter;

import static org.assertj.core.api.Assertions.assertThat;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SearchIndexingHeaderWriterTest {
    @ParameterizedTest
    @ValueSource(strings = {
        "/panel", "/panel/", "/panel/settings/general", "/%70anel/settings", "/panel/auth", "/auth", "/auth/link", "/setup", "/setup/email",
        "/ticket/SUPPORT-100001", "/replay", "/replay/shared-token", "/voice/shared-token", "/verify/token", "/reset-password",
        "/accept-invitation", "/upload-evidence/token", "/article", "/an-unknown-page"
    })
    void aPageThatIsNotPublicStaysOutOfSearchEngines(String path) {
        assertThat(robots(path, true)).isEqualTo("noindex");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/", "/knowledgebase", "/knowledgebase/", "/article/server-rules", "/appeal", "/submit-ticket", "/submit-ticket/bug", "/privacy/moderation"
    })
    void aPublicPageCanBeIndexed(String path) {
        assertThat(robots(path, true)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/assets/index-abc123.js", "/favicon.ico", "/v1/public/settings", "/v1/panel/tickets"})
    void filesAndApiAnswersCarryNoIndexingRule(String path) {
        assertThat(robots(path, true)).isNull();
    }

    @Test
    void theRootLeadsToThePanelSignInWhileTheHomepageIsOff() {
        assertThat(robots("/", false)).isEqualTo("noindex");
        assertThat(robots("/knowledgebase", false)).isNull();
    }

    @Nullable
    private static String robots(String path, boolean homepageShown) {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new SearchIndexingHeaderWriter(() -> homepageShown).writeHeaders(new MockHttpServletRequest("GET", path), response);
        return response.getHeader(SearchIndexingHeaderWriter.HEADER);
    }
}
