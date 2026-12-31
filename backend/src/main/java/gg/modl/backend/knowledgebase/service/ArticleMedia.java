package gg.modl.backend.knowledgebase.service;

import gg.modl.backend.knowledgebase.data.KnowledgebaseArticle;
import gg.modl.backend.knowledgebase.repository.KnowledgebaseArticleRepository;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.repository.AttachedFileRepository;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import gg.modl.backend.storage.service.UploadAttachments;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ArticleMedia {
    private final StoredObjectUrlResolver urls;
    private final UploadAttachments attachments;
    private final KnowledgebaseArticleRepository articles;
    private final AttachedFileRepository attachedFiles;

    Set<String> keysIn(@Nullable String text) {
        if (text == null) {
            return Set.of();
        }
        return StoredMediaLinks.linksIn(text).stream()
            .map(urls::keyOf)
            .flatMap(Optional::stream)
            .filter(key -> StorageKeyUtils.belongsTo(key, MediaCategory.ARTICLE))
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    void attach(@Nullable String text) {
        if (text != null) {
            attachedFiles.lockMentioned(text);
        }
        attachments.attach(keysIn(text));
    }

    void replaced(@Nullable String before, @Nullable String after) {
        attach(after);
        releaseUnmentioned(keysIn(before));
    }

    void removed(Collection<KnowledgebaseArticle> removed) {
        releaseUnmentioned(removed.stream()
            .flatMap(article -> keysIn(article.getContent()).stream())
            .collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    private void releaseUnmentioned(Set<String> keys) {
        attachments.release(keys.stream().filter(key -> !articles.existsMentioning(key)).toList());
    }
}
