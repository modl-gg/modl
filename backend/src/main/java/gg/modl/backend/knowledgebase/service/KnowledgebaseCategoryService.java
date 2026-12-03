package gg.modl.backend.knowledgebase.service;

import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.validation.RequiredText;
import gg.modl.backend.knowledgebase.data.KnowledgebaseCategory;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseCategoryPatch;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseCategoryRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.CreateCategoryRequest;
import gg.modl.proto.modl.v1.UpdateCategoryRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class KnowledgebaseCategoryService {
    private final KnowledgebaseCategoryRepository categoryRepository;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public List<KnowledgebaseCategory> getAllCategories(Server server) {
        return categoryRepository.findAllOrdered();
    }

    public List<KnowledgebaseCategory> getVisibleCategories(Server server) {
        return categoryRepository.findVisibleOrdered();
    }

    public Optional<KnowledgebaseCategory> getCategoryById(Server server, String id) {
        return categoryRepository.findById(id);
    }

    public Map<String, KnowledgebaseCategory> getCategoriesByIds(Collection<String> ids) {
        return categoryRepository.findByIds(ids);
    }

    public Map<String, KnowledgebaseCategory> getVisibleCategoriesByIds(Server server, Collection<String> ids) {
        return categoryRepository.findByIds(ids).entrySet().stream()
            .filter(entry -> entry.getValue().isVisible())
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public KnowledgebaseCategory createCategory(Server server, CreateCategoryRequest request) {
        return unitOfWork.write(() -> insertCategory(request));
    }

    private KnowledgebaseCategory insertCategory(CreateCategoryRequest request) {
        String id = EntityIds.next();
        Instant now = clock.instant();
        categoryRepository.insert(KnowledgebaseCategory.builder()
            .id(id)
            .name(request.getName())
            .slug(unusedSlug(request.getName(), id, null))
            .description(request.hasDescription() ? request.getDescription() : null)
            .ordinal(categoryRepository.findMaxOrdinal() + 1)
            .isVisible(true)
            .createdAt(now)
            .updatedAt(now)
            .build());
        return categoryRepository.findById(id).orElseThrow();
    }

    public Optional<KnowledgebaseCategory> updateCategory(Server server, String id, UpdateCategoryRequest request) {
        String name = RequiredText.notBlankIfPresent(request.hasName() ? request.getName() : null, "The category name");
        return unitOfWork.write(() -> categoryRepository.update(id, KnowledgebaseCategoryPatch.builder()
            .name(name)
            .slug(name != null ? unusedSlug(name, id, id) : null)
            .description(request.hasDescription() ? request.getDescription() : null)
            .visible(request.hasIsVisible() ? request.getIsVisible() : null)
            .updatedAt(clock.instant())
            .build()));
    }

    private String unusedSlug(String name, String categoryId, @Nullable String excludedId) {
        return KnowledgebaseSlugs.unused(name, categoryId, KNOWLEDGEBASE_CATEGORIES.SLUG,
            slug -> categoryRepository.existsBySlug(slug, excludedId));
    }

    public boolean deleteCategory(Server server, String id) {
        return unitOfWork.write(() -> categoryRepository.deleteById(id));
    }

    public void reorderCategories(Server server, List<String> ids) {
        unitOfWork.write(() -> categoryRepository.reorder(ids));
    }
}
