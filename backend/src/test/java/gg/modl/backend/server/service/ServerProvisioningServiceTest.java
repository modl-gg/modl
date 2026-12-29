package gg.modl.backend.server.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.homepage.repository.HomepageCardRepository;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.data.StarterArticles;
import gg.modl.backend.knowledgebase.data.StarterArticles.StarterArticle;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleRepository;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseCategoryRepository;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentTypeEditor;
import gg.modl.backend.role.service.RoleService;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.ticket.settings.DefaultQuickResponses;
import gg.modl.backend.ticket.settings.DefaultTicketForms;
import gg.modl.backend.ticket.settings.DefaultTicketLabels;
import gg.modl.backend.ticket.settings.QuickResponseSettings;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.ticket.settings.TicketLabelSettings;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class ServerProvisioningServiceTest {
    private static final List<String> SEEDED_TYPES = List.of(SettingsType.AI_MODERATION, SettingsType.TICKET_FORMS,
        SettingsType.QUICK_RESPONSES, SettingsType.GENERAL, SettingsType.TICKET_LABELS).stream().map(SettingsType::id).toList();

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private HomepageCardRepository cards;
    private KnowledgebaseCategoryRepository categories;
    private KnowledgebaseArticleRepository articles;
    private RoleService roleService;
    private ServerProvisioningService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        cards = mock(HomepageCardRepository.class);
        categories = mock(KnowledgebaseCategoryRepository.class);
        articles = mock(KnowledgebaseArticleRepository.class);
        roleService = mock(RoleService.class);
        service = new ServerProvisioningService(kit.settingsRepository(), categories, articles, cards, mock(PunishmentTypeEditor.class),
            roleService, kit.unitOfWork(), kit.database().jsonColumns(), kit.clock());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void theFirstRunSeedsEverySettingsRowAtVersionOneWithoutAServerName() {
        service.provision(kit.server());

        assertThat(SEEDED_TYPES).allSatisfy(type -> assertThat(kit.version(type)).isEqualTo(1));
        assertThat(kit.stored("general")).doesNotContainKey("serverDisplayName");
    }

    @Test
    void theSeededAiModerationDocumentIsTheSingleSetOfDefaults() {
        service.provision(kit.server());

        Map<String, Object> stored = kit.stored(SettingsType.AI_MODERATION.id());
        AIModerationSettings decoded =
            SettingsCodec.withoutDefaults(AIModerationSettings.class, AIModerationSettings::defaults).decodeStrict(stored);

        assertThat(decoded).isEqualTo(AIModerationSettings.defaults());
        assertThat(stored).isEqualTo(SettingsCodec.toDocument(AIModerationSettings.defaults()));
        assertThat(decoded.getAiPunishmentConfigs()).containsOnlyKeys("6", "7");
        assertThat(decoded.isEnableAIReview()).isFalse();
        assertThat(decoded.isEnableAutomatedActions()).isFalse();
    }

    @Test
    void aLaterRunNeverOverwritesWhatWasEdited() {
        kit.store("ticketLabels", Map.of("labels", List.of()));

        service.provision(kit.server());
        service.provision(kit.server());

        assertThat(kit.stored("ticketLabels")).isEqualTo(Map.of("labels", List.of()));
        assertThat(kit.version("ticketLabels")).isEqualTo(1);
    }

    @Test
    void theSeededDocumentsHoldTheDefaultsOfTheirTypes() {
        service.provision(kit.server());

        assertThat(SettingsCodec.withoutDefaults(TicketFormSettings.class, TicketFormSettings::new)
            .decodeStrict(kit.stored(SettingsType.TICKET_FORMS.id()))).isEqualTo(DefaultTicketForms.create());
        assertThat(SettingsCodec.withoutDefaults(QuickResponseSettings.class, QuickResponseSettings::new)
            .decodeStrict(kit.stored(SettingsType.QUICK_RESPONSES.id()))).isEqualTo(DefaultQuickResponses.create());
        assertThat(SettingsCodec.withoutDefaults(TicketLabelSettings.class, TicketLabelSettings::new)
            .decodeStrict(kit.stored(SettingsType.TICKET_LABELS.id())).getLabels())
            .usingRecursiveFieldByFieldElementComparatorIgnoringFields("id")
            .isEqualTo(DefaultTicketLabels.create().getLabels());
    }

    @Test
    void aStartNeverBringsBackDeletedContentButKeepsTheSuperAdminRole() {
        service.provision(kit.server());

        verifyNoInteractions(cards, categories, articles);
        verify(roleService).ensureSuperAdminRole(kit.server());
        verifyNoMoreInteractions(roleService);
    }

    @Test
    void theContentIsSeededOnlyInsideAWriteUnit() {
        assertThatThrownBy(() -> service.seedContent(kit.server())).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(cards, categories, articles, roleService);
    }

    @Test
    void theContentHoldsTheDefaultRolesOfTheDefaultPunishmentTypes() {
        seedContent();

        verify(roleService, atLeastOnce()).createDefaultRoles(kit.server(), DefaultPunishmentTypes.getAll());
    }

    @Test
    void theCategoriesAreSeededInOrder() {
        assertThat(seedContent()).extracting(KnowledgebaseCategory::getName, KnowledgebaseCategory::getOrdinal, KnowledgebaseCategory::isVisible)
            .containsExactly(tuple("Rules", 0, true), tuple("Guides", 1, true), tuple("News", 2, true));
    }

    @Test
    void theCardsLeadToThePublicFormsAndTheSeededCategories() {
        List<String> categoryIds = seedContent().stream().map(KnowledgebaseCategory::getId).toList();

        ArgumentCaptor<HomepageCard> inserted = ArgumentCaptor.forClass(HomepageCard.class);
        verify(cards, atLeastOnce()).insert(inserted.capture());
        List<HomepageCard> seeded = committed(inserted.getAllValues(), 6);
        assertThat(seeded)
            .extracting(HomepageCard::getTitle, HomepageCard::getActionType, HomepageCard::getActionUrl, HomepageCard::getCategoryId)
            .containsExactly(
                tuple("Appeal a punishment", "url", "/appeal", null),
                tuple("Apply for staff", "url", "/submit-ticket/apply", null),
                tuple("Contact staff", "url", "/submit-ticket/support", null),
                tuple("Rules", "category_dropdown", null, categoryIds.get(0)),
                tuple("Guides", "category_dropdown", null, categoryIds.get(1)),
                tuple("News", "category_dropdown", null, categoryIds.get(2)));
        assertThat(seeded).extracting(HomepageCard::getOrdinal).containsExactly(0, 1, 2, 3, 4, 5);
        assertThat(seeded).allSatisfy(card -> {
            assertThat(card.getId()).hasSize(16);
            assertThat(card.isEnabled()).isTrue();
            assertThat(card.getDescription()).isNull();
            assertThat(card.getCreatedAt()).isEqualTo(kit.clock().instant());
        });
    }

    @Test
    void theQuickResponsesUsePlainSentenceCase() {
        service.provision(kit.server());

        assertThat(quickResponseNames(kit.stored("quickResponses")))
            .contains("Accept", "No violation", "Ask for evidence", "Pardon", "Uphold", "Chat reports")
            .noneMatch(name -> name.contains(" - "))
            .allMatch(name -> name.equals(name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT)));
    }

    @Test
    void theStarterArticlesAreSeededIntoTheirDefaultCategoriesInOrder() {
        Map<String, String> slugByCategoryId = new HashMap<>();
        seedContent().forEach(category -> slugByCategoryId.put(category.getId(), category.getSlug()));

        ArgumentCaptor<KnowledgebaseArticle> inserted = ArgumentCaptor.forClass(KnowledgebaseArticle.class);
        verify(articles, atLeastOnce()).insert(inserted.capture());
        List<KnowledgebaseArticle> seeded = committed(inserted.getAllValues(), StarterArticles.ALL.size());
        assertThat(seeded).extracting(KnowledgebaseArticle::getSlug)
            .containsExactlyElementsOf(StarterArticles.ALL.stream().map(StarterArticle::slug).toList());
        assertThat(seeded).extracting(article -> slugByCategoryId.get(article.getCategoryId()))
            .containsExactlyElementsOf(StarterArticles.ALL.stream().map(StarterArticle::categorySlug).toList());
        assertThat(seeded).extracting(KnowledgebaseArticle::getOrdinal).containsExactly(0, 0, 1, 0);
        assertThat(seeded).allSatisfy(article -> {
            assertThat(article.isVisible()).isTrue();
            assertThat(article.isStarter()).isTrue();
            assertThat(article.getId()).hasSize(16);
            assertThat(article.getCreatedAt()).isEqualTo(kit.clock().instant());
        });
    }

    private List<KnowledgebaseCategory> seedContent() {
        kit.unitOfWork().write(() -> service.seedContent(kit.server()));
        ArgumentCaptor<KnowledgebaseCategory> inserted = ArgumentCaptor.forClass(KnowledgebaseCategory.class);
        verify(categories, atLeastOnce()).insert(inserted.capture());
        return committed(inserted.getAllValues(), 3);
    }

    private static <T> List<T> committed(List<T> attempts, int perAttempt) {
        return attempts.subList(attempts.size() - perAttempt, attempts.size());
    }

    private static List<String> quickResponseNames(Map<String, Object> quickResponses) {
        List<String> names = new ArrayList<>();
        for (Object category : (List<?>) quickResponses.get("categories")) {
            Map<?, ?> fields = (Map<?, ?>) category;
            names.add(String.valueOf(fields.get("name")));
            for (Object action : (List<?>) fields.get("actions")) {
                names.add(String.valueOf(((Map<?, ?>) action).get("name")));
            }
        }
        return names;
    }
}
