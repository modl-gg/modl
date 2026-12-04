package gg.modl.backend.knowledgebase.controller;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;

final class KnowledgebaseNotFound {
    static final String ARTICLE_CODE = "KNOWLEDGEBASE_ARTICLE_NOT_FOUND";
    static final String CATEGORY_CODE = "KNOWLEDGEBASE_CATEGORY_NOT_FOUND";

    private KnowledgebaseNotFound() {
    }

    static ResourceNotFoundException article() {
        return new ResourceNotFoundException("Article not found", ARTICLE_CODE);
    }

    static ResourceNotFoundException category() {
        return new ResourceNotFoundException("Category not found", CATEGORY_CODE);
    }
}
