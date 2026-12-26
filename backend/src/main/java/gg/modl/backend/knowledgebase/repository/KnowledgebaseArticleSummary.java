package gg.modl.backend.knowledgebase.repository;

public record KnowledgebaseArticleSummary(
    String id,
    String categoryId,
    String title,
    String slug,
    int ordinal,
    boolean visible
) {
}
