package gg.modl.backend.server.service;

import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.homepage.data.HomepageCard;
import gg.modl.backend.homepage.data.HomepageCardAction;
import gg.modl.backend.homepage.repository.HomepageCardRepository;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.data.StarterArticles;
import gg.modl.backend.knowledgebase.data.StarterArticles.StarterArticle;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleRepository;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseCategoryRepository;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentTypeEditor;
import gg.modl.backend.role.service.RoleService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.repository.SettingsRepository;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.ticket.settings.DefaultQuickResponses;
import gg.modl.backend.ticket.settings.DefaultTicketForms;
import gg.modl.backend.ticket.settings.DefaultTicketLabels;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ServerProvisioningService {
    private static final String RULES = "rules-policies";
    private static final String GUIDES = "guides-troubleshooting";
    private static final String NEWS = "news-updates";
    private static final Map<String, Object> GENERAL_SETTINGS = Map.of("homepageIconUrl", "", "panelIconUrl", "");

    private final SettingsRepository settingsRepository;
    private final KnowledgebaseCategoryRepository knowledgebaseCategoryRepository;
    private final KnowledgebaseArticleRepository knowledgebaseArticleRepository;
    private final HomepageCardRepository homepageCardRepository;
    private final PunishmentTypeEditor punishmentTypeEditor;
    private final RoleService roleService;
    private final UnitOfWork unitOfWork;
    private final JsonColumns jsonColumns;
    private final Clock clock;

    public void seedContent(Server server) {
        UnitFrame.requireWrite();
        Instant now = clock.instant();
        Map<String, String> categoryIds = seedKnowledgebaseCategories(now);
        seedStarterArticles(categoryIds, now);
        seedHomepageCards(categoryIds, now);
        roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());
    }

    public void provision(Server server) {
        List<String> failures = new ArrayList<>();
        Exception firstError = null;

        for (Map.Entry<String, Runnable> step : provisioningSteps(server).entrySet()) {
            try {
                step.getValue().run();
            } catch (Exception e) {
                log.error("[Provisioning] Step '{}' failed", step.getKey(), e);
                failures.add(step.getKey() + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                if (firstError == null) {
                    firstError = e;
                }
            }
        }

        if (!failures.isEmpty()) {
            throw new ProvisioningException(
                "Provisioning failed [" + String.join("; ", failures) + "]",
                firstError);
        }
    }

    private Map<String, Runnable> provisioningSteps(Server server) {
        Map<String, Runnable> steps = new LinkedHashMap<>();
        steps.put("seedPunishmentTypes", () -> punishmentTypeEditor.seedDefaultTypes(server));
        steps.put("seedAIModerationSettings", () -> seedSettings(SettingsType.AI_MODERATION, AIModerationSettings::defaults));
        steps.put("seedTicketForms", () -> seedSettings(SettingsType.TICKET_FORMS, DefaultTicketForms::create));
        steps.put("seedQuickResponses", () -> seedSettings(SettingsType.QUICK_RESPONSES, DefaultQuickResponses::create));
        steps.put("seedGeneralSettings", () -> seedSettings(SettingsType.GENERAL, () -> GENERAL_SETTINGS));
        steps.put("seedTicketLabelSettings", () -> seedSettings(SettingsType.TICKET_LABELS, DefaultTicketLabels::create));
        steps.put("ensureSuperAdminRole", () -> roleService.ensureSuperAdminRole(server));
        return steps;
    }

    private void seedSettings(SettingsType type, Supplier<Object> defaults) {
        if (settingsRepository.find(type.id()).isPresent()) {
            return;
        }
        String json = jsonColumns.write(SettingsCodec.toDocument(defaults.get()));
        unitOfWork.write(() -> {
            settingsRepository.insertIfAbsent(type.id(), json);
        });
    }

    private Map<String, String> seedKnowledgebaseCategories(Instant now) {
        List<KnowledgebaseCategory> categories = List.of(
            category("Rules", RULES, now),
            category("Guides", GUIDES, now),
            category("News", NEWS, now));
        Map<String, String> idsBySlug = new LinkedHashMap<>();
        for (KnowledgebaseCategory category : categories) {
            category.setOrdinal(idsBySlug.size());
            knowledgebaseCategoryRepository.insert(category);
            idsBySlug.put(category.getSlug(), category.getId());
        }
        return idsBySlug;
    }

    private static KnowledgebaseCategory category(String name, String slug, Instant now) {
        return KnowledgebaseCategory.builder()
            .id(EntityIds.next())
            .name(name)
            .slug(slug)
            .isVisible(true)
            .createdAt(now)
            .updatedAt(now)
            .build();
    }

    private void seedStarterArticles(Map<String, String> categoryIds, Instant now) {
        Map<String, Integer> nextOrdinal = new LinkedHashMap<>();
        for (StarterArticle starter : StarterArticles.ALL) {
            String categoryId = seeded(categoryIds, starter.categorySlug());
            int ordinal = nextOrdinal.merge(categoryId, 1, Integer::sum) - 1;
            knowledgebaseArticleRepository.insert(KnowledgebaseArticle.builder()
                .id(EntityIds.next())
                .title(starter.title())
                .slug(starter.slug())
                .content(starter.content())
                .categoryId(categoryId)
                .ordinal(ordinal)
                .isVisible(true)
                .starter(true)
                .createdAt(now)
                .updatedAt(now)
                .build());
        }
    }

    private void seedHomepageCards(Map<String, String> categoryIds, Instant now) {
        List<HomepageCard> cards = List.of(
            linkCard("Appeal a punishment", "Scale", "/appeal"),
            linkCard("Apply for staff", "UserPlus", "/submit-ticket/apply"),
            linkCard("Contact staff", "MessageCircle", "/submit-ticket/support"),
            categoryCard("Rules", "BookOpen", seeded(categoryIds, RULES)),
            categoryCard("Guides", "HelpCircle", seeded(categoryIds, GUIDES)),
            categoryCard("News", "Newspaper", seeded(categoryIds, NEWS)));
        for (int ordinal = 0; ordinal < cards.size(); ordinal++) {
            HomepageCard card = cards.get(ordinal);
            card.setOrdinal(ordinal);
            card.setCreatedAt(now);
            card.setUpdatedAt(now);
            homepageCardRepository.insert(card);
        }
    }

    private static HomepageCard linkCard(String title, String icon, String url) {
        return card(title, icon, HomepageCardAction.LINK).actionUrl(url).build();
    }

    private static HomepageCard categoryCard(String title, String icon, String categoryId) {
        return card(title, icon, HomepageCardAction.CATEGORY).categoryId(categoryId).build();
    }

    private static HomepageCard.HomepageCardBuilder card(String title, String icon, HomepageCardAction action) {
        return HomepageCard.builder()
            .id(EntityIds.next())
            .title(title)
            .icon(icon)
            .actionType(action.storedType())
            .isEnabled(true);
    }

    private static String seeded(Map<String, String> categoryIds, String slug) {
        String id = categoryIds.get(slug);
        if (id == null) {
            throw new IllegalStateException("The knowledgebase category " + slug + " is not seeded");
        }
        return id;
    }
}
