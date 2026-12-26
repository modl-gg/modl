package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueEntry;
import gg.modl.backend.hostedimport.model.SubjectCount;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentMapperCardTest {
    @TempDir
    Path directory;

    @Test
    void aCategoryCardWhoseCategoryIsNotImportedIsSkippedAndEveryOtherCardIsKept() throws IOException {
        ArchiveIndex index = ImportTestContexts.index(new HostedArchiveFixture()
            .line("knowledgebasecategories", "{\"_id\":\"rules\",\"name\":\"Rules\",\"slug\":\"rules\"}")
            .line("homepagecards", "{\"_id\":\"kept\",\"title\":\"Rules\",\"actionType\":\"category_dropdown\",\"categoryId\":\"rules\"}")
            .line("homepagecards", "{\"_id\":\"dangling\",\"title\":\"Gone\",\"actionType\":\"category_dropdown\",\"categoryId\":\"gone\"}")
            .line("homepagecards", "{\"_id\":\"unlinked\",\"title\":\"None\",\"actionType\":\"category_dropdown\"}")
            .line("homepagecards", "{\"_id\":\"link\",\"title\":\"Appeal\",\"actionType\":\"url\",\"actionUrl\":\"/appeal\"}"), directory);
        ImportContext context = ImportTestContexts.context(index);
        ContentMapper content = new ContentMapper(context);
        String rules = content.categories().getFirst().getId();

        assertThat(content.cards()).extracting(HomepageCard::getTitle, HomepageCard::getCategoryId)
            .containsExactly(tuple("Rules", rules), tuple("Appeal", null));

        SubjectCount cards = context.issues().tally().counts().get(ImportSubject.CARDS);
        assertThat(cards.imported()).isEqualTo(2);
        assertThat(cards.skipped()).isEqualTo(2);
        assertThat(context.issues().tally().issues().get(IssueCode.REFERENCE_DANGLING).count()).isEqualTo(1);
    }

    @Test
    void aCardThePanelWouldRefuseIsNotImportedAndNamed() throws IOException {
        ImportContext context = context(new HostedArchiveFixture()
            .line("homepagecards", link("kept", "  Store  ", "https://store.example.net"))
            .line("homepagecards", link("untitled", "   ", "https://store.example.net"))
            .line("homepagecards", link("unlinked", "Store", ""))
            .line("homepagecards", link("unsafe", "Store", "javascript:alert(1)"))
            .line("homepagecards", link("endless", "Store", "https://store.example.net/" + "a".repeat(2_048))));

        assertThat(new ContentMapper(context).cards()).extracting(HomepageCard::getTitle, HomepageCard::getActionUrl)
            .containsExactly(tuple("Store", "https://store.example.net"));

        assertThat(context.issues().tally().counts().get(ImportSubject.CARDS)).isEqualTo(new SubjectCount(0, 1, 4));
        assertThat(context.issues().tally().issues().get(IssueCode.RECORD_REJECTED))
            .isEqualTo(new IssueEntry(4, List.of("untitled", "unlinked", "unsafe", "endless")));
    }

    @Test
    void aTitleAndADescriptionAreCutToWhatThePanelAccepts() throws IOException {
        ImportContext context = context(new HostedArchiveFixture().line("homepagecards", "{\"_id\":\"long\",\"title\":\"" + "t".repeat(129)
            + "\",\"description\":\"" + "d".repeat(501) + "\",\"actionType\":\"url\",\"actionUrl\":\"/appeal\"}"));

        HomepageCard card = new ContentMapper(context).cards().getFirst();

        assertThat(card.getTitle()).isEqualTo("t".repeat(128));
        assertThat(card.getDescription()).isEqualTo("d".repeat(500));
        assertThat(context.issues().tally().issues().get(IssueCode.VALUE_TRUNCATED).count()).isEqualTo(2);
    }

    @Test
    void onlyAsManyCardsAsThePanelAcceptsAreImported() throws IOException {
        HostedArchiveFixture fixture = new HostedArchiveFixture();
        for (int card = 1; card <= 51; card++) {
            fixture.line("homepagecards", link("card-" + card, "Card " + card, "/appeal"));
        }
        ImportContext context = context(fixture);

        assertThat(new ContentMapper(context).cards()).hasSize(50);
        assertThat(context.issues().tally().issues().get(IssueCode.RECORD_REJECTED)).isEqualTo(new IssueEntry(1, List.of("card-51")));
    }

    private ImportContext context(HostedArchiveFixture fixture) throws IOException {
        return ImportTestContexts.context(ImportTestContexts.index(fixture, directory));
    }

    private static String link(String id, String title, String url) {
        return "{\"_id\":\"" + id + "\",\"title\":\"" + title + "\",\"actionType\":\"url\",\"actionUrl\":\"" + url + "\"}";
    }
}
