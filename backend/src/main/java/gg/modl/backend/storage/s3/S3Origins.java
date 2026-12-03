package gg.modl.backend.storage.s3;

import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.storage.StorageProperties;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

public final class S3Origins {
    private static final String AWS_GLOBAL_ENDPOINT = "https://s3.amazonaws.com";

    private S3Origins() {
    }

    public static Set<String> of(StorageProperties.S3 settings) {
        Set<String> origins = new LinkedHashSet<>();
        originOf(settings.publicBaseUrl()).ifPresent(origins::add);
        settings.endpointOverride().ifPresentOrElse(
            endpoint -> originOf(endpoint).ifPresent(origins::add),
            () -> {
                origins.add(AWS_GLOBAL_ENDPOINT);
                origins.add("https://s3.%s.amazonaws.com".formatted(settings.region()));
            });
        return origins;
    }

    public static Optional<String> originOf(String url) {
        return HttpOrigin.parse(url).map(HttpOrigin::value);
    }
}
