package gg.modl.backend.auth;

import gg.modl.backend.auth.repository.PanelLoginTokenRepository;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.email.EmailAddressUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LoginLinkRevocation {
    private final PanelLoginTokenRepository panelLoginTokenRepository;
    private final UnitOfWork unitOfWork;

    public void revoke(String email) {
        String identity = EmailAddressUtil.normalize(email);
        if (identity != null) {
            unitOfWork.write(() -> panelLoginTokenRepository.deleteForIdentity(identity));
        }
    }
}
