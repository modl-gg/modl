package gg.modl.backend.appeal.service;

import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.backend.appeal.repository.AppealCodeRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class WaitingAppealCodes {
    private final AppealRules rules;
    private final AppealCodeRepository codes;
    private final Clock clock;

    public List<AppealCode> of(Server server, UUID player) {
        try {
            return rules.codeRequired(server) ? codes.findValidOfPlayer(player.toString(), clock.instant()) : List.of();
        } catch (RuntimeException e) {
            log.warn("Could not look up the appeal codes of a player who is logging in", e);
            return List.of();
        }
    }
}
