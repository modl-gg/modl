package gg.modl.backend.knowledgebase.repository;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.database.ConcurrentUpdateException;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class JooqKnowledgebaseCategoryRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final Instant LATER = NOW.plusSeconds(60);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void categoriesRoundTripInAStableOrder(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            assertThat(repository.hasAny()).isFalse();
            assertThat(repository.findMaxOrdinal()).isEqualTo(-1);
            KnowledgebaseCategory described = category("b", 1, NOW, true);
            described.setDescription("Guides 📘");
            database.unitOfWork().write(() -> {
                repository.insert(category("late", 1, LATER, true));
                repository.insert(described);
                repository.insert(category("hidden", 0, NOW, false));
                repository.insert(category("a", 1, NOW, true));
            });

            assertThat(repository.hasAny()).isTrue();
            assertThat(repository.findMaxOrdinal()).isEqualTo(1);
            assertThat(repository.findById("b")).contains(described);
            assertThat(repository.findAllOrdered()).extracting(KnowledgebaseCategory::getId)
                .containsExactly("hidden", "a", "b", "late");
            assertThat(repository.findVisibleOrdered()).extracting(KnowledgebaseCategory::getId)
                .containsExactly("a", "b", "late");
        }
    }

    @SqlContractTest
    void findByIdsAcceptsMoreIdsThanOneChunk(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            List<String> ids = IntStream.range(0, 501).mapToObj(index -> "category-" + index).toList();
            database.unitOfWork().write(() -> ids.forEach(id -> repository.insert(category(id, 0, NOW, true))));

            assertThat(repository.findByIds(ids)).containsOnlyKeys(ids);
            assertThat(repository.findByIds(ids)).allSatisfy((id, category) -> assertThat(category.getId()).isEqualTo(id));
            assertThat(repository.findByIds(List.of())).isEmpty();
        }
    }

    @SqlContractTest
    void anIdLongerThanItsColumnMatchesNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            KnowledgebaseCategory category = category("category", 0, NOW, true);
            database.unitOfWork().write(() -> repository.insert(category));
            String overLong = "x".repeat(TextLimits.limit(KNOWLEDGEBASE_CATEGORIES.ID) + 1);
            KnowledgebaseCategoryPatch patch = KnowledgebaseCategoryPatch.builder().name("Renamed").updatedAt(LATER).build();

            assertThat(repository.findById(overLong)).isEmpty();
            assertThat(repository.findByIds(List.of(overLong, "category"))).containsOnlyKeys("category");
            Optional<KnowledgebaseCategory> updated = database.unitOfWork().write(() -> repository.update(overLong, patch));
            assertThat(updated).isEmpty();
            assertThat(database.unitOfWork().write(() -> repository.deleteById(overLong)).booleanValue()).isFalse();
            assertThat(repository.findAllOrdered()).containsExactly(category);
        }
    }

    @SqlContractTest
    void aSlugIsTakenForEveryCategoryButItself(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(category("taken", 0, NOW, true)));

            assertThat(repository.existsBySlug("taken", null)).isTrue();
            assertThat(repository.existsBySlug("taken", "taken")).isFalse();
            assertThat(repository.existsBySlug("taken", "other")).isTrue();
            assertThat(repository.existsBySlug("free", null)).isFalse();
        }
    }

    @SqlContractTest
    void anUpdateChangesOnlyThePatchedColumns(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            KnowledgebaseCategory category = category("category", 2, NOW, true);
            database.unitOfWork().write(() -> repository.insert(category));

            KnowledgebaseCategoryPatch patch = KnowledgebaseCategoryPatch.builder()
                .name("Renamed").slug("renamed").visible(false).updatedAt(LATER).build();
            Optional<KnowledgebaseCategory> updated = database.unitOfWork().write(() -> repository.update("category", patch));

            category.setName("Renamed");
            category.setSlug("renamed");
            category.setVisible(false);
            category.setUpdatedAt(LATER);
            assertThat(updated).contains(category);
            Optional<KnowledgebaseCategory> missing = database.unitOfWork().write(() -> repository.update("missing", patch));
            assertThat(missing).isEmpty();
        }
    }

    @SqlContractTest
    void aSlugBelongsToOneCategory(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            database.unitOfWork().write(() -> repository.insert(category("rules", 0, NOW, true)));
            KnowledgebaseCategory second = category("second", 1, NOW, true);
            second.setSlug("rules");

            assertThatThrownBy(() -> database.unitOfWork().write(() -> repository.insert(second)))
                .isInstanceOf(ConcurrentUpdateException.class);
            assertThat(repository.findAllOrdered()).extracting(KnowledgebaseCategory::getId).containsExactly("rules");
        }
    }

    @SqlContractTest
    void reorderAndDeleteChangeTheStoredRows(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqKnowledgebaseCategoryRepository repository = repository(database);
            database.unitOfWork().write(() -> {
                repository.insert(category("a", 0, NOW, true));
                repository.insert(category("b", 1, NOW, true));
            });

            database.unitOfWork().write(() -> repository.reorder(List.of("b", "a")));

            assertThat(repository.findAllOrdered())
                .extracting(KnowledgebaseCategory::getId, KnowledgebaseCategory::getOrdinal)
                .containsExactly(tuple("b", 0), tuple("a", 1));
            assertThat(database.unitOfWork().write(() -> repository.deleteById("a")).booleanValue()).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.deleteById("a")).booleanValue()).isFalse();
            assertThat(repository.findById("a")).isEmpty();
        }
    }

    private static JooqKnowledgebaseCategoryRepository repository(SqlTestDatabase database) {
        return new JooqKnowledgebaseCategoryRepository(database.dsl(), database.insertIfAbsent());
    }

    private static KnowledgebaseCategory category(String id, int ordinal, Instant createdAt, boolean visible) {
        return KnowledgebaseCategory.builder()
            .id(id)
            .name("Category " + id)
            .slug(id)
            .ordinal(ordinal)
            .isVisible(visible)
            .createdAt(createdAt)
            .updatedAt(createdAt)
            .build();
    }
}
