package gg.modl.backend.hostedimport.repository;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.jooq.tables.records.InvitationsRecord;
import gg.modl.backend.database.jooq.tables.records.KnowledgebaseCategoriesRecord;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.database.jooq.tables.records.PunishmentsRecord;
import gg.modl.backend.database.jooq.tables.records.StaffRecord;
import gg.modl.backend.database.jooq.tables.records.StaffRolesRecord;
import gg.modl.backend.database.jooq.tables.records.TicketsRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.data.StarterArticles;
import gg.modl.backend.knowledgebase.data.StarterArticles.StarterArticle;
import gg.modl.backend.knowledgebase.repository.JooqKnowledgebaseArticleRepository;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticlePatch;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jooq.TableRecord;
import org.junit.jupiter.api.io.TempDir;

class JooqImportTargetRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String CATEGORY = "category";
    private static final String OWNER_EMAIL = "owner@example.com";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void seededStarterArticlesDoNotCountAsArticles(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqImportTargetRepository targets = targets(database);
            assertThat(targets.hasArticlesBesidesStarters()).isFalse();

            insertCategory(database);
            insertStarters(database, StarterArticles.ALL);

            assertThat(targets.hasArticlesBesidesStarters()).isFalse();
        }
    }

    @SqlContractTest
    void aStarterArticleWithChangedTextFromAnOlderReleaseStillDoesNotCount(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            insertCategory(database);
            StarterArticle first = StarterArticles.ALL.getFirst();
            insertStarters(database, List.of(new StarterArticle(first.categorySlug(), first.title(), first.slug(), "Older text")));

            assertThat(targets(database).hasArticlesBesidesStarters()).isFalse();
        }
    }

    @SqlContractTest
    void anEditedStarterArticleCountsAsAnArticle(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            insertCategory(database);
            insertStarters(database, StarterArticles.ALL);
            KnowledgebaseArticle first = article(StarterArticles.ALL.getFirst());

            database.unitOfWork().write(() -> articles(database).update(first,
                KnowledgebaseArticlePatch.builder().content("Edited").updatedAt(NOW.plusSeconds(1)).build()));

            assertThat(targets(database).hasArticlesBesidesStarters()).isTrue();
        }
    }

    @SqlContractTest
    void hidingAStarterArticleKeepsItAStarter(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            insertCategory(database);
            insertStarters(database, StarterArticles.ALL);
            KnowledgebaseArticle first = article(StarterArticles.ALL.getFirst());

            database.unitOfWork().write(() -> articles(database).update(first,
                KnowledgebaseArticlePatch.builder().visible(false).updatedAt(NOW.plusSeconds(1)).build()));

            assertThat(targets(database).hasArticlesBesidesStarters()).isFalse();
        }
    }

    @SqlContractTest
    void anArticleThatWasNotSeededCountsEvenUnderAStarterSlug(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            insertCategory(database);
            KnowledgebaseArticle own = article(StarterArticles.ALL.getFirst());
            own.setStarter(false);
            database.unitOfWork().write(() -> articles(database).insert(own));

            assertThat(targets(database).hasArticlesBesidesStarters()).isTrue();
        }
    }

    @SqlContractTest
    void anyPunishmentCounts(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqImportTargetRepository targets = targets(database);
            assertThat(targets.hasPunishments()).isFalse();

            insert(database, player("p1"), punishment("pun-1", "p1"));

            assertThat(targets.hasPunishments()).isTrue();
        }
    }

    @SqlContractTest
    void onlyStaffBesidesTheOwnerCount(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqImportTargetRepository targets = targets(database);
            assertThat(targets.hasStaffOtherThan(OWNER_EMAIL)).isFalse();

            insert(database, staff("owner", OWNER_EMAIL));
            assertThat(targets.hasStaffOtherThan(OWNER_EMAIL)).isFalse();

            insert(database, staff("moderator", "moderator@example.com"));
            assertThat(targets.hasStaffOtherThan(OWNER_EMAIL)).isTrue();
        }
    }

    @SqlContractTest
    void onlyInvitationsThatExpireLaterAreActive(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqImportTargetRepository targets = targets(database);
            assertThat(targets.hasActiveInvitations(NOW)).isFalse();

            insert(database, invitation("expired", NOW.minusSeconds(1)), invitation("expiring", NOW));
            assertThat(targets.hasActiveInvitations(NOW)).isFalse();

            insert(database, invitation("open", NOW.plusSeconds(1)));
            assertThat(targets.hasActiveInvitations(NOW)).isTrue();
        }
    }

    @SqlContractTest
    void existingTicketIdsSkipUnknownDuplicateAndOverLongIds(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            insert(database, ticket("BUG-1"), ticket("BUG-2"));
            String overLong = "x".repeat(TextLimits.limit(TICKETS.ID) + 1);

            assertThat(targets(database).existingTicketIds(List.of("BUG-1", "BUG-2", "BUG-3", "BUG-1", overLong)))
                .containsExactlyInAnyOrder("BUG-1", "BUG-2");
        }
    }

    @SqlContractTest
    void existingTicketIdsAreFoundPastTheFirstChunk(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            insert(database, ticket("BUG-0"), ticket("BUG-" + (InClauseChunks.CHUNK_SIZE + 5)));
            List<String> ids = IntStream.rangeClosed(0, InClauseChunks.CHUNK_SIZE + 10).mapToObj(index -> "BUG-" + index).toList();

            assertThat(targets(database).existingTicketIds(ids))
                .containsExactlyInAnyOrder("BUG-0", "BUG-" + (InClauseChunks.CHUNK_SIZE + 5));
        }
    }

    @SqlContractTest
    void roleNamesLeaveOutTheReplacedRoles(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqImportTargetRepository targets = targets(database);
            Set<String> before = targets.roleNamesLowerExcept(List.of());
            insert(database, role("mods", "Moderators"), role("admins", "Admins"), role("helpers", "Helpers"));

            assertThat(targets.roleNamesLowerExcept(List.of("admins")))
                .containsAll(before)
                .contains("moderators", "helpers")
                .doesNotContain("admins");
        }
    }

    private static void insert(SqlTestDatabase database, TableRecord<?>... rows) {
        database.unitOfWork().write(() -> List.of(rows).forEach(row -> database.dsl().insertInto(row.getTable()).set(row).execute()));
    }

    private static PlayersRecord player(String id) {
        PlayersRecord player = new PlayersRecord();
        player.setId(id);
        player.setMinecraftUuid(UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString());
        player.setUsername("Player_" + id);
        player.setUsernameLower("player_" + id);
        player.setCreatedAt(NOW);
        return player;
    }

    private static PunishmentsRecord punishment(String id, String playerId) {
        PunishmentsRecord punishment = new PunishmentsRecord();
        punishment.setId(id);
        punishment.setPlayerId(playerId);
        punishment.setTypeOrdinal(0);
        punishment.setIssuedAt(NOW);
        punishment.setEnforcementCategory("BAN");
        punishment.setActiveUntilAt(NOW.plusSeconds(3600));
        return punishment;
    }

    private static StaffRecord staff(String id, String email) {
        StaffRecord staff = new StaffRecord();
        staff.setId(id);
        staff.setEmail(email);
        staff.setUsername(id);
        staff.setUsernameLower(id);
        staff.setCreatedAt(NOW);
        staff.setUpdatedAt(NOW);
        return staff;
    }

    private static InvitationsRecord invitation(String id, Instant expiresAt) {
        InvitationsRecord invitation = new InvitationsRecord();
        invitation.setId(id);
        invitation.setEmail(id + "@example.com");
        invitation.setTokenHash("hash-" + id);
        invitation.setExpiresAt(expiresAt);
        invitation.setCreatedAt(NOW);
        invitation.setUpdatedAt(NOW);
        return invitation;
    }

    private static TicketsRecord ticket(String id) {
        TicketsRecord ticket = new TicketsRecord();
        ticket.setId(id);
        ticket.setType("support");
        ticket.setStatus("open");
        ticket.setPublicAccessKey("key-" + id);
        ticket.setCreatedAt(NOW);
        ticket.setUpdatedAt(NOW);
        return ticket;
    }

    private static StaffRolesRecord role(String id, String name) {
        StaffRolesRecord role = new StaffRolesRecord();
        role.setId(id);
        role.setName(name);
        role.setNameLower(name.toLowerCase(Locale.ROOT));
        role.setCreatedAt(NOW);
        role.setUpdatedAt(NOW);
        return role;
    }

    private static JooqImportTargetRepository targets(SqlTestDatabase database) {
        return new JooqImportTargetRepository(database.dsl(), database.unitOfWork());
    }

    private static JooqKnowledgebaseArticleRepository articles(SqlTestDatabase database) {
        return new JooqKnowledgebaseArticleRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent());
    }

    private static void insertStarters(SqlTestDatabase database, List<StarterArticle> starters) {
        JooqKnowledgebaseArticleRepository articles = articles(database);
        database.unitOfWork().write(() -> starters.forEach(starter -> articles.insert(article(starter))));
    }

    private static KnowledgebaseArticle article(StarterArticle starter) {
        return KnowledgebaseArticle.builder()
            .id(starter.slug())
            .categoryId(CATEGORY)
            .title(starter.title())
            .slug(starter.slug())
            .content(starter.content())
            .isVisible(true)
            .starter(true)
            .createdAt(NOW)
            .updatedAt(NOW)
            .build();
    }

    private static void insertCategory(SqlTestDatabase database) {
        KnowledgebaseCategoriesRecord row = new KnowledgebaseCategoriesRecord();
        row.setId(CATEGORY);
        row.setName(CATEGORY);
        row.setSlug(CATEGORY);
        row.setCreatedAt(NOW);
        row.setUpdatedAt(NOW);
        database.unitOfWork().write(() -> database.dsl().insertInto(KNOWLEDGEBASE_CATEGORIES).set(row).execute());
    }
}
