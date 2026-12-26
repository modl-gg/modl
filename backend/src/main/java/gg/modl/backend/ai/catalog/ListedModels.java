package gg.modl.backend.ai.catalog;

import gg.modl.backend.ai.model.AiModelInfo;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;

final class ListedModels {
    private static final String RESOURCE_PREFIX = "models/";
    private static final String LATEST_TAG = ":latest";
    private static final char VARIANT_SEPARATOR = ':';
    private static final Pattern SNAPSHOT_DATE = Pattern.compile("-[0-9]{8}");

    private ListedModels() {
    }

    static Optional<AiModelInfo> find(List<AiModelInfo> models, String configured) {
        String name = withoutPrefix(configured);
        return first(models, configured::equals)
            .or(() -> named(models, name))
            .or(() -> named(models, name + LATEST_TAG))
            .or(() -> newestSnapshot(models, name))
            .or(() -> withoutVariant(name).flatMap(base -> named(models, base)));
    }

    private static Optional<AiModelInfo> named(List<AiModelInfo> models, String name) {
        return first(models, id -> withoutPrefix(id).equals(name));
    }

    private static Optional<AiModelInfo> newestSnapshot(List<AiModelInfo> models, String name) {
        return models.stream()
            .filter(model -> snapshotOf(withoutPrefix(model.id()), name))
            .max(Comparator.comparing(model -> withoutPrefix(model.id())));
    }

    private static boolean snapshotOf(String id, String name) {
        return id.startsWith(name) && SNAPSHOT_DATE.matcher(id.substring(name.length())).matches();
    }

    private static Optional<String> withoutVariant(String name) {
        int separator = name.indexOf(VARIANT_SEPARATOR);
        return separator > 0 ? Optional.of(name.substring(0, separator)) : Optional.empty();
    }

    private static Optional<AiModelInfo> first(List<AiModelInfo> models, Predicate<String> matches) {
        return models.stream().filter(model -> matches.test(model.id())).findFirst();
    }

    private static String withoutPrefix(String id) {
        return id.startsWith(RESOURCE_PREFIX) ? id.substring(RESOURCE_PREFIX.length()) : id;
    }
}
