package gg.modl.backend.player.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.service.StoredMediaLinks;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MinecraftEvidenceLinks {
    static final String URL = "url";

    private final StoredMediaLinks mediaLinks;
    private final PublicUrls publicUrls;

    public PunishmentView forDelivery(PunishmentView view) {
        if (view.evidence().isEmpty()) {
            return view;
        }
        List<Map<String, Object>> evidence = view.evidence().stream().map(this::withAbsoluteUrl).toList();
        return view.withEvidence(evidence);
    }

    String absolute(String url) {
        String current = mediaLinks.current(url);
        return StoredObjectRoute.keyOf(current).isPresent() ? publicUrls.absolute(current) : current;
    }

    private Map<String, Object> withAbsoluteUrl(Map<String, Object> evidence) {
        if (!(evidence.get(URL) instanceof String url) || url.isBlank()) {
            return evidence;
        }
        Map<String, Object> resolved = new LinkedHashMap<>(evidence);
        resolved.put(URL, absolute(url));
        return resolved;
    }
}
