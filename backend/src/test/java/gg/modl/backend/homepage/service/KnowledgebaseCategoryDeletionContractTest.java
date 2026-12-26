package gg.modl.backend.homepage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;

import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.homepage.data.HomepageCardAction;
import gg.modl.backend.homepage.data.HomepageCardEdit;
import gg.modl.backend.homepage.data.HomepageLayout;
import gg.modl.backend.homepage.data.HomepageLayoutEdit;
import gg.modl.backend.homepage.repository.JooqHomepageCardRepository;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.knowledgebase.KnowledgebaseHarness;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.service.KnowledgebaseCategoryService;
import gg.modl.backend.server.connection.OnlinePlayerCount;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.proto.modl.v1.CreateCategoryRequest;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class KnowledgebaseCategoryDeletionContractTest {
    private static final String OWNER = "owner@example.com";

    private static final HomepageLayoutEdit NO_TEXT = new HomepageLayoutEdit(null, "", "", false, List.of());

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void deletingACategoryRemovesItsCardsSoTheHomepageStaysSavable(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            Services services = Services.on(kit);
            KnowledgebaseCategory deleted = services.category("Guides");
            KnowledgebaseCategory kept = services.category("Rules");
            VersionedSettings<HomepageLayout> saved = services.homepage().change(kit.server(), OWNER, 0, NO_TEXT, List.of(
                category(null, "Guides", deleted.getId()),
                link(null, "Appeal", "/appeal"),
                category(null, "Rules", kept.getId()),
                category(null, "More guides", deleted.getId())));

            assertThat(services.categories().deleteCategory(kit.server(), deleted.getId())).isTrue();

            List<HomepageCard> remaining = services.cardRows().findAllOrdered();
            assertThat(remaining).extracting(HomepageCard::getTitle, HomepageCard::getCategoryId)
                .containsExactly(tuple("Appeal", null), tuple("Rules", kept.getId()));
            VersionedSettings<HomepageLayout> afterDelete = services.homepage().versioned();
            assertThat(afterDelete.version()).isGreaterThan(saved.version());
            assertThat(afterDelete.data().cardsRevision()).isEqualTo(saved.data().cardsRevision() + 1);

            List<HomepageCardEdit> unchanged = remaining.stream().map(KnowledgebaseCategoryDeletionContractTest::editOf).toList();
            VersionedSettings<HomepageLayout> resaved = services.homepage().change(kit.server(), OWNER, afterDelete.version(),
                new HomepageLayoutEdit(null, "Survival since 2012", "", false, List.of()), unchanged);
            assertThat(resaved.data().tagline()).isEqualTo("Survival since 2012");
        }
    }

    @SqlContractTest
    void deletingACategoryNoCardPointsAtLeavesTheHomepageVersionAlone(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            Services services = Services.on(kit);
            KnowledgebaseCategory unused = services.category("News");
            VersionedSettings<HomepageLayout> saved = services.homepage().change(kit.server(), OWNER, 0, NO_TEXT,
                List.of(link(null, "Appeal", "/appeal")));

            assertThat(services.categories().deleteCategory(kit.server(), unused.getId())).isTrue();

            assertThat(services.homepage().versioned().version()).isEqualTo(saved.version());
            assertThat(services.cardRows().findAllOrdered()).extracting(HomepageCard::getTitle).containsExactly("Appeal");
        }
    }

    private static HomepageCardEdit editOf(HomepageCard card) {
        HomepageCardAction action = HomepageCardAction.ofStored(card.getActionType());
        return new HomepageCardEdit(card.getId(), card.getTitle(), "", "", action,
            action == HomepageCardAction.LINK ? card.getActionUrl() : "", card.getCategoryId(), card.isEnabled());
    }

    private static HomepageCardEdit link(@Nullable String id, String title, String url) {
        return new HomepageCardEdit(id, title, "", "", HomepageCardAction.LINK, url, "", true);
    }

    private static HomepageCardEdit category(@Nullable String id, String title, String categoryId) {
        return new HomepageCardEdit(id, title, "", "", HomepageCardAction.CATEGORY, "", categoryId, true);
    }

    private record Services(KnowledgebaseCategoryService categories, JooqHomepageCardRepository cardRows,
                            HomepageSettingsService homepage, InstanceTestKit kit) {
        static Services on(InstanceTestKit kit) {
            SqlTestDatabase database = kit.database();
            KnowledgebaseHarness knowledgebase = KnowledgebaseHarness.on(database);
            JooqHomepageCardRepository cardRows = new JooqHomepageCardRepository(database.dsl());
            HomepageCardService cards = new HomepageCardService(cardRows, knowledgebase.categoryRows(), knowledgebase.articles(),
                database.unitOfWork(), database.clock());
            HomepageSettingsService homepage = new HomepageSettingsService(kit.documents(), kit.unitOfWork(),
                CommittedAudits.in(kit.unitOfWork()).auditor(), mock(OnlinePlayerCount.class), cards);
            return new Services(knowledgebase.categories(homepage), cardRows, homepage, kit);
        }

        KnowledgebaseCategory category(String name) {
            return categories.createCategory(kit.server(), CreateCategoryRequest.newBuilder().setName(name).build());
        }
    }
}
