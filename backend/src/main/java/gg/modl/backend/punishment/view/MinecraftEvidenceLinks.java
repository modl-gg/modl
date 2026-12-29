package gg.modl.backend.punishment.view;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.punishment.dto.response.PunishmentEvidenceView;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.service.StoredMediaLinks;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MinecraftEvidenceLinks {
    private final StoredMediaLinks mediaLinks;
    private final PublicUrls publicUrls;

    public PunishmentView forDelivery(PunishmentView view) {
        if (view.evidence().isEmpty()) {
            return view;
        }
        List<PunishmentEvidenceView> evidence = view.evidence().stream().map(this::withAbsoluteUrl).toList();
        return view.withEvidence(evidence);
    }

    String absolute(String url) {
        String current = mediaLinks.current(url);
        return StoredObjectRoute.keyOf(current).isPresent() ? publicUrls.absolute(current) : current;
    }

    private PunishmentEvidenceView withAbsoluteUrl(PunishmentEvidenceView evidence) {
        String url = evidence.url();
        if (url == null || url.isBlank()) {
            return evidence;
        }
        return evidence.withUrl(absolute(url));
    }
}
