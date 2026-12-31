package gg.modl.backend.appeal.service;

import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.backend.appeal.data.AppealCodeOffer;
import gg.modl.backend.appeal.data.TypedAppealCode;
import gg.modl.backend.appeal.repository.AppealCodeRepository;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AppealCodeService {
    static final Duration LIFETIME = Duration.ofMinutes(15);
    static final String REQUIRED = "APPEAL_CODE_REQUIRED";
    static final String EXPIRED = "APPEAL_CODE_EXPIRED";
    static final String NOT_NEEDED = "APPEAL_CODE_NOT_NEEDED";
    static final String LOCKED = "APPEAL_CODE_LOCKED";

    private final AppealRules rules;
    private final AppealCodeRepository codes;
    private final AppealCodeBudgets budgets;
    private final PunishmentRepository punishmentRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public AppealCodeOffer offer(Server server, String punishmentId) {
        if (!rules.codeRequired(server)) {
            throw new ConflictException("Appeals need no code right now", NOT_NEEDED);
        }
        WaitingCode waiting = unitOfWork.write(() -> waitingWhenAppealable(server, punishmentId));
        boolean told = waiting.shownInChat() && tellInChat(server, waiting.code());
        return new AppealCodeOffer(waiting.validFor(), waiting.shownInChat(), waiting.shownInChat() && !told);
    }

    private WaitingCode waitingWhenAppealable(Server server, String requestedId) {
        PunishmentRecord appealed = punishmentRepository.findById(requestedId)
            .orElseThrow(() -> new ResourceNotFoundException("Punishment not found"));
        String punishmentId = appealed.punishment().getId();
        rules.requireAppealable(server, appealed.punishment());
        rules.requireAnotherAppeal(server, punishmentId);

        Instant now = clock.instant();
        String playerUuid = UuidUtils.normalize(appealed.playerMinecraftUuid());
        boolean shownInChat = !statusCalculator.holdsBan(punishmentRepository.findEnforcementRelevant(appealed.playerId(), now));
        AppealCode code = codes.findValid(punishmentId, now)
            .filter(valid -> valid.playerUuid().equals(playerUuid))
            .orElseGet(() -> newCode(punishmentId, playerUuid, now));
        return new WaitingCode(code, Duration.between(now, code.expiresAt()), shownInChat);
    }

    private AppealCode newCode(String punishmentId, String playerUuid, Instant now) {
        AppealCode code = new AppealCode(punishmentId, playerUuid, AppealCodeFormat.generate(), now.plus(LIFETIME));
        codes.replace(code);
        return code;
    }

    private boolean tellInChat(Server server, AppealCode code) {
        if (!budgets.mayTellInChat(code.punishmentId())) {
            return false;
        }
        realtimeEventPublisher.pushAppealCode(server, AppealCodeProto.of(code));
        return true;
    }

    <T> T countingWrongCodes(Server server, String punishmentId, TypedAppealCode typed, Supplier<T> submission) {
        if (!rules.codeRequired(server) || !AppealCodeFormat.couldMatch(typed.code())) {
            return submission.get();
        }
        AppealCodeBudgets.Guess guess = budgets.guess(punishmentId, typed.clientNetwork());
        if (!guess.take()) {
            throw new TooManyRequestsException("Too many wrong appeal codes; try again later", LOCKED, guess.blockedFor());
        }
        boolean wrong = false;
        try {
            return submission.get();
        } catch (WrongAppealCodeException failure) {
            wrong = true;
            throw failure;
        } finally {
            if (!wrong) {
                guess.giveBack();
            }
        }
    }

    void useUp(Server server, String punishmentId, String playerUuid, TypedAppealCode typed) {
        if (!rules.codeRequired(server)) {
            return;
        }
        if (AppealCodeFormat.normalize(typed.code()).isEmpty()) {
            throw new ValidationException("An appeal code from the game is needed", REQUIRED);
        }
        AppealCode waiting = codes.findValid(punishmentId, clock.instant())
            .filter(code -> code.playerUuid().equals(playerUuid))
            .orElseThrow(() -> new ValidationException("The appeal code is no longer valid", EXPIRED));
        if (!AppealCodeFormat.matches(waiting.code(), typed.code())) {
            throw new WrongAppealCodeException();
        }
        codes.useUp(punishmentId);
    }

    private record WaitingCode(AppealCode code, Duration validFor, boolean shownInChat) {
    }
}
