package gg.modl.backend.hostedimport.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.mapping.ArchiveIndex;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueLog;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportedUrlsTest {
    private static final String KEY = HostedArchiveFixture.PREFIX + "evidence/a";
    private static final String DOTTED = HostedArchiveFixture.PREFIX + "evidence/b.png";
    private static final String SPACED = HostedArchiveFixture.PREFIX + "evidence/c d.png";
    private static final String DOTTED_LOCAL_URL = "/v1/objects/modl_instance/evidence/b.png";

    @TempDir
    Path directory;

    private IssueLog issues;
    private ImportedUrls urls;

    @BeforeEach
    void setUp() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture().object("evidence/a", "x").object("evidence/b.png", "y")
            .object("evidence/c d.png", "w").object("replays/r.modlreplay", "z"), directory);
        issues = new IssueLog();
        urls = new ImportedUrls(index.manifest(), index.keyPlan(), ImportTestContexts.storage(), issues);
    }

    @Test
    void anExportedKeyBehindAPublicBaseIsRewrittenWithTrailingPunctuationKept() {
        assertThat(urls.rewriteText("see " + HostedArchiveFixture.BASE_URL + DOTTED + ". thanks"))
            .isEqualTo("see /v1/objects/modl_instance/evidence/b.png. thanks");
        assertThat(urls.rewriteText("(" + HostedArchiveFixture.BASE_URL + DOTTED + "?v=2)"))
            .isEqualTo("(/v1/objects/modl_instance/evidence/b.png)");
    }

    @Test
    void wordsAfterAUrlWithAQueryOrFragmentAreKept() {
        assertThat(urls.rewriteText(HostedArchiveFixture.BASE_URL + DOTTED + "?v=2 here is my proof, he was flying"))
            .isEqualTo(DOTTED_LOCAL_URL + " here is my proof, he was flying");
        assertThat(urls.rewriteText(HostedArchiveFixture.BASE_URL + DOTTED + "?v=2")).isEqualTo(DOTTED_LOCAL_URL);
        assertThat(urls.rewriteText("https://old-bucket.example.com/" + DOTTED + "#frag and more words"))
            .isEqualTo(DOTTED_LOCAL_URL + " and more words");
    }

    @Test
    void aWholeValueKeyThatContainsASpaceStillResolves() {
        String local = "/v1/objects/" + urls.localKey(SPACED).orElseThrow();

        assertThat(urls.rewriteText(HostedArchiveFixture.BASE_URL + SPACED)).isEqualTo(local);
        assertThat(urls.rewriteText(HostedArchiveFixture.BASE_URL + SPACED + "?v=2")).isEqualTo(local);
    }

    @Test
    void aMissingFileIsNeverResolvedToAnotherFileThatSharesItsPrefix() {
        String missing = HostedArchiveFixture.BASE_URL + KEY + ".png";
        assertThat(urls.rewriteText(missing)).isEqualTo(missing);
        assertThat(issues.tally().issues()).containsKey(IssueCode.URL_LEFT_REMOTE);
    }

    @Test
    void anOtherHostUrlIsRewrittenOnlyForAnExactExportedKey() {
        assertThat(urls.rewriteText("https://old-bucket.example.com/" + DOTTED)).isEqualTo("/v1/objects/modl_instance/evidence/b.png");
        String near = "https://old-bucket.example.com/" + DOTTED + "x";
        assertThat(urls.rewriteText(near)).isEqualTo(near);
    }

    @Test
    void aReplayObjectIsNeverRewrittenToAStorageUrl() {
        String replay = HostedArchiveFixture.BASE_URL + HostedArchiveFixture.PREFIX + "replays/r.modlreplay";

        assertThat(urls.rewriteText(replay)).isEqualTo(replay);
        assertThat(urls.rewriteText("https://old-bucket.example.com/" + HostedArchiveFixture.PREFIX + "replays/r.modlreplay"))
            .doesNotStartWith("/v1/objects/");
    }

    @Test
    void oldPanelLinksBecomeRelativeAndOtherLinksStay() {
        assertThat(urls.rewriteText("https://example.modl.gg/replay?id=r1")).isEqualTo("/replay?id=r1");
        assertThat(urls.rewriteText("https://example.com/page")).isEqualTo("https://example.com/page");
    }

    @Test
    void articleAndTicketLinksOfEitherOldDomainBecomeRelative() {
        assertThat(urls.rewriteText("read https://play.example.com/article/rules.")).isEqualTo("read /article/rules.");
        assertThat(urls.rewriteText("https://example.modl.gg/submit-ticket/bug")).isEqualTo("/submit-ticket/bug");
        assertThat(urls.rewriteText("https://EXAMPLE.modl.gg/article/rules")).isEqualTo("/article/rules");
        assertThat(issues.tally().issues()).isEmpty();
    }

    @Test
    void theBareOldDomainBecomesTheHomepage() {
        assertThat(urls.rewriteText("https://play.example.com")).isEqualTo("/");
        assertThat(urls.rewriteText("https://play.example.com/")).isEqualTo("/");
        assertThat(urls.rewriteText("Visit https://play.example.com, please")).isEqualTo("Visit /, please");
        assertThat(issues.tally().issues()).isEmpty();
    }

    @Test
    void anUnknownPathOfTheOldDomainStaysAndIsReported() {
        for (String link : List.of("https://play.example.com/store", "https://play.example.com//evil.test",
            "https://play.example.com?ref=1")) {
            issues.clear();

            assertThat(urls.rewriteText(link)).isEqualTo(link);
            assertThat(issues.tally().issues()).containsKey(IssueCode.URL_LEFT_REMOTE);
        }
    }

    @Test
    void aDomainThatOnlyStartsLikeTheOldOneIsNotTouchedOrReported() {
        for (String link : List.of("https://play.example.com.evil.test/article/rules", "https://play.example.com:8443/article/rules")) {
            assertThat(urls.rewriteText(link)).isEqualTo(link);
        }
        assertThat(issues.tally().issues()).isEmpty();
    }

    @Test
    void rawKeyMembersAreMappedAndUnsafeSchemesNeutralisedInUntrustedMaps() {
        Map<String, Object> rewritten = urls.rewriteUntrustedMap(Map.of("key", DOTTED, "link", "javascript:alert(1)",
            "nested", List.of(Map.of("key", "unknown"))));
        assertThat(rewritten).containsEntry("key", "modl_instance/evidence/b.png").containsEntry("link", "");
        assertThat(rewritten.get("nested")).isEqualTo(List.of(Map.of("key", "unknown")));
    }

    @Test
    void safeUrlRefusesScriptUrls() {
        assertThat(urls.safeUrl("javascript:alert(1)")).isNull();
        assertThat(urls.safeUrl(HostedArchiveFixture.BASE_URL + KEY)).isEqualTo("/v1/objects/modl_instance/evidence/a");
    }
}
