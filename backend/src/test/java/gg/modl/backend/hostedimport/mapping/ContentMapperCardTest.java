package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.SubjectCount;
import java.io.IOException;
import java.nio.file.Path;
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
}
