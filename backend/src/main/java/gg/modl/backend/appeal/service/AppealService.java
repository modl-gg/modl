package gg.modl.backend.appeal.service;

import gg.modl.backend.appeal.data.TypedAppealCode;
import gg.modl.backend.appeal.dto.request.CreateAppealRequest;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.text.VisibleText;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.punishment.data.GeneratedNotes;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.ticket.dto.response.OpenedTicket;
import gg.modl.backend.ticket.repository.TicketSummary;
import gg.modl.backend.ticket.data.AppealSubject;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.access.ContactEmailPolicy;
import gg.modl.backend.ticket.content.TicketDataKeys;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.service.TicketInserter;
import gg.modl.backend.ticket.notification.TicketOpenedAnnouncer;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.service.TicketPublicLinks;
import gg.modl.backend.ticket.service.TicketReplyAppender;
import gg.modl.backend.ticket.service.TicketResponseAssembler;
import gg.modl.backend.ticket.form.AcceptedForm;
import gg.modl.backend.ticket.form.FormIntake;
import gg.modl.backend.ticket.form.OfferedForm;
import gg.modl.backend.ticket.media.VisitorUploadFolders;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AppealService {
    private static final String NOT_FOUND_MESSAGE = "Appeal not found";
    private static final String LOCKED_MESSAGE = "Appeal is locked and cannot accept new replies";
    private static final String SYSTEM_ISSUER = "System";
    private static final String UNKNOWN_PLAYER = "Unknown";

    private final TicketRepository ticketRepository;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentMutationService punishmentMutationService;
    private final AppealRules appealRules;
    private final AppealCodeService appealCodes;
    private final TicketInserter ticketInserter;
    private final TicketOpenedAnnouncer openedAnnouncer;
    private final TicketMessages ticketMessages;
    private final TicketReplyAppender replyAppender;
    private final FormIntake formIntake;
    private final TicketResponseAssembler ticketResponseAssembler;
    private final TicketPublicLinks publicLinks;
    private final ContactEmailPolicy contactEmailPolicy;
    private final PunishmentTypeService punishmentTypeService;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public Optional<Ticket> getAppealRaw(Server server, String appealId) {
        return ticketRepository.findById(appealId).filter(ticket -> ticket.getType() == TicketCategory.APPEAL);
    }

    public TicketResponse toResponse(Server server, Ticket appeal) {
        return ticketResponseAssembler.toTicketResponse(server, appeal);
    }

    public OpenedTicket createAppeal(Server server, CreateAppealRequest request, TypedAppealCode code) {
        requireWithinLimits(request);
        String punishmentId = requireAppealed(request).punishment().getId();
        Ticket created = appealCodes.countingWrongCodes(server, punishmentId, code,
            () -> unitOfWork.write(() -> submitAppeal(server, request, code)));
        return new OpenedTicket(ticketResponseAssembler.toTicketResponse(server, created), publicLinks.of(created));
    }

    private static void requireWithinLimits(CreateAppealRequest request) {
        TicketInputLimits.requireMessage("reason", request.reason());
        TicketInputLimits.requireMessage("evidence", request.evidence());
        TicketInputLimits.requireForm("additionalData", request.additionalData());
        TicketInputLimits.requireAnswers(request.additionalData());
        TicketInputLimits.requireAttachments(request.attachments());
    }

    private Ticket submitAppeal(Server server, CreateAppealRequest request, TypedAppealCode code) {
        PunishmentRecord appealed = requireAppealed(request);
        String playerUuid = UuidUtils.normalize(appealed.playerMinecraftUuid());
        appealRules.requireAppealable(server, appealed.punishment());
        String contactEmail = contactEmailPolicy.accept(request.email(), contactEmailPolicy.forAppeals());

        String punishmentId = appealed.punishment().getId();
        punishmentRepository.patch(punishmentId, appealed.version(), PunishmentPatch.NONE);
        appealRules.requireAnotherAppeal(server, punishmentId);
        appealCodes.useUp(server, punishmentId, playerUuid, code);

        Instant now = clock.instant();
        AcceptedForm form = formIntake.accept(
            offeredForm(server, appealed.punishment().getTypeOrdinal()), request.additionalData(), request.attachments(),
            VisitorUploadFolders.forOpening(TicketCategory.APPEAL));
        String username = appealed.playerUsername() != null ? appealed.playerUsername() : UNKNOWN_PLAYER;

        Map<String, Object> data = new LinkedHashMap<>();
        new AppealSubject(punishmentId, playerUuid).writeTo(data);
        if (contactEmail != null) {
            data.put(TicketDataKeys.CONTACT_EMAIL, contactEmail);
        }

        TicketReply initialReply = TicketReply.builder()
            .id(EntityIds.next())
            .name(username)
            .content(buildInitialContent(request, form.message()))
            .type("player")
            .created(now)
            .staff(false)
            .attachments(form.attachments())
            .build();

        Ticket appeal = Ticket.builder()
            .type(TicketCategory.APPEAL)
            .status(TicketStatus.OPEN)
            .appealWorkflowStatus(AppealWorkflowStatus.OPEN)
            .subject("Appeal for punishment " + punishmentId)
            .creatorName(username)
            .creatorUuid(playerUuid)
            .replies(new ArrayList<>(List.of(initialReply)))
            .data(data)
            .formData(form.answers())
            .locked(false)
            .created(now)
            .updatedAt(now)
            .build();

        Ticket saved = ticketInserter.insertNew(server, TicketCategory.APPEAL.getTicketPrefix(), appeal);
        punishmentMutationService.linkAppealToPunishment(server, playerUuid, punishmentId, saved.getId(),
            punishmentNote(GeneratedNotes.appealOpened(saved.getId()), SYSTEM_ISSUER, now));
        openedAnnouncer.opened(server, saved);
        return saved;
    }

    private PunishmentRecord requireAppealed(CreateAppealRequest request) {
        String playerUuid = UuidUtils.normalize(request.playerUuid());
        return punishmentRepository.findById(request.punishmentId())
            .filter(punishment -> playerUuid.equals(UuidUtils.normalize(punishment.playerMinecraftUuid())))
            .orElseThrow(() -> new ResourceNotFoundException("Punishment not found for the specified player"));
    }

    private OfferedForm offeredForm(Server server, int typeOrdinal) {
        return OfferedAppealForm.of(
            punishmentTypeService.getPunishmentTypeByOrdinal(server, typeOrdinal).map(PunishmentType::getAppealForm).orElse(null));
    }

    private String buildInitialContent(CreateAppealRequest request, String formMessage) {
        StringBuilder content = new StringBuilder();

        if (VisibleText.isIn(request.reason())) {
            content.append(request.reason()).append("\n");
        }

        if (VisibleText.isIn(request.evidence())) {
            content.append("Evidence: ").append(request.evidence()).append("\n");
        }

        if (!formMessage.isEmpty()) {
            content.append("\n").append(formMessage).append("\n");
        }

        String body = content.toString().trim();
        if (body.isEmpty()) {
            return "Appeal submitted for punishment " + request.punishmentId() + ".";
        }
        return body;
    }

    public TicketReply addPublicReply(Server server, String appealId, String content, @Nullable List<Object> attachments) {
        return unitOfWork.write(() -> {
            TicketSummary appeal = ticketRepository.findSummaries(List.of(appealId)).stream()
                .filter(summary -> summary.getType() == TicketCategory.APPEAL)
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND_MESSAGE));
            Instant now = clock.instant();
            TicketReply reply = ticketMessages.playerReply(appeal.getCreatorName(), content, attachments,
                VisitorUploadFolders.forReply(appeal.getType(), appeal.getId()), now);
            return replyAppender.appendPlayerReply(appeal.getId(), reply, LOCKED_MESSAGE, now);
        });
    }

    private static PunishmentNote punishmentNote(String text, String issuerName, Instant now) {
        return new PunishmentNote(IdGenerator.generateShortId(), text, now, issuerName, null);
    }
}
