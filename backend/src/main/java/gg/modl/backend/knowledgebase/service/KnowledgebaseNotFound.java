package gg.modl.backend.knowledgebase.service;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;

public final class KnowledgebaseNotFound {
    public static final String ARTICLE_CODE = "KNOWLEDGEBASE_ARTICLE_NOT_FOUND";
    public static final String CATEGORY_CODE = "KNOWLEDGEBASE_CATEGORY_NOT_FOUND";

    private KnowledgebaseNotFound() {
    }

    public static ResourceNotFoundException article() {
        return new ResourceNotFoundException("Article not found", ARTICLE_CODE);
    }

    public static ResourceNotFoundException category() {
        return new ResourceNotFoundException("Category not found", CATEGORY_CODE);
    }
}
