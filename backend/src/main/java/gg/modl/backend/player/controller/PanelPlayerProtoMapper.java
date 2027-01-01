package gg.modl.backend.player.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.addressValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.nullToEmpty;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalBoolean;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.iplookup.model.VpnStatus;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.player.address.LinkedAccountResponse;
import gg.modl.backend.player.dto.response.PlayerDetailResponse;
import gg.modl.backend.player.dto.response.PlayerNotesPage;
import gg.modl.backend.player.dto.response.PlayerPunishmentsPage;
import gg.modl.backend.player.dto.response.PlayerSearchResult;
import gg.modl.backend.punishment.dto.response.PunishmentSearchResult;
import gg.modl.backend.punishment.dto.request.AddEvidenceRequest;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.ticket.controller.PanelTicketProtoMapper;
import gg.modl.backend.punishment.dto.request.CreateEvidenceRequest;
import gg.modl.backend.punishment.dto.request.CreateNoteRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ModifyPunishmentTicketsRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.punishment.dto.response.PunishmentResponse;
import gg.modl.backend.punishment.dto.response.LinkedBanView;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.replay.dto.PlayerReplayResponse;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.proto.modl.v1.BackendNoteEntry;
import gg.modl.proto.modl.v1.PanelAddEvidenceRequest;
import gg.modl.proto.modl.v1.PanelAddModificationRequest;
import gg.modl.proto.modl.v1.PanelCreatePunishmentRequest;
import gg.modl.proto.modl.v1.PanelFindAndLinkAccountsResponse;
import gg.modl.proto.modl.v1.PanelLinkedAccountsResponse;
import gg.modl.proto.modl.v1.PanelLinkedBanEntry;
import gg.modl.proto.modl.v1.PanelLinkedBansResponse;
import gg.modl.proto.modl.v1.PanelReportReply;
import gg.modl.proto.modl.v1.PlayerNotesPageResponse;
import gg.modl.proto.modl.v1.PlayerPunishmentsPageResponse;
import gg.modl.proto.modl.v1.PlayerReplaysResponse;
import gg.modl.proto.modl.v1.PlayerSearchResultsResponse;
import gg.modl.proto.modl.v1.PunishmentSearchResultsResponse;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import gg.modl.backend.punishment.controller.MuteChannelProtos;

final class PanelPlayerProtoMapper {

    private PanelPlayerProtoMapper() {
    }

    static PlayerSearchResultsResponse toPlayerSearchResults(List<PlayerSearchResult> results) {
        PlayerSearchResultsResponse.Builder builder = PlayerSearchResultsResponse.newBuilder();
        results.forEach(result -> builder.addItems(toPlayerSearchResult(result)));
        return builder.build();
    }

    static gg.modl.proto.modl.v1.PlayerSearchResult toPlayerSearchResult(PlayerSearchResult result) {
        return gg.modl.proto.modl.v1.PlayerSearchResult.newBuilder()
            .setUuid(nullToEmpty(result.uuid()))
            .setUsername(nullToEmpty(result.username()))
            .setStatus(nullToEmpty(result.status()))
            .setIsOnline(result.isOnline())
            .build();
    }

    static gg.modl.proto.modl.v1.PlayerDetailResponse toPlayerDetail(PlayerDetailResponse detail) {
        gg.modl.proto.modl.v1.PlayerDetailResponse.Builder builder = gg.modl.proto.modl.v1.PlayerDetailResponse.newBuilder()
            .setId(nullToEmpty(detail.id()))
            .setMinecraftUuid(nullToEmpty(detail.minecraftUuid()))
            .setSocial(nullToEmpty(detail.social()))
            .setGameplay(nullToEmpty(detail.gameplay()))
            .setSocialPoints(detail.socialPoints())
            .setGameplayPoints(detail.gameplayPoints())
            .setPlaytimeHours(detail.playtimeHours());

        detail.usernames().forEach(username -> builder.addUsernames(toUsernameEntry(username)));
        detail.notes().notes().forEach(note -> builder.addNotes(toBackendNoteEntry(note)));
        builder.setNextNotesCursor(nullToEmpty(detail.notes().nextCursor()));
        detail.ipAddresses().forEach(ip -> builder.addIpAddresses(toIpEntry(ip)));
        detail.punishments().punishments().forEach(punishment -> builder.addPunishments(toPunishment(punishment)));
        builder.setNextPunishmentsCursor(nullToEmpty(detail.punishments().nextCursor()));
        builder.setPunishmentCount(detail.punishmentCount());
        builder.setCurrentPunishmentCount(detail.currentPunishmentCount());

        if (detail.data() != null) {
            builder.setData(ProtoMapperSupport.legacyStruct(detail.data()));
        }
        if (detail.latestIPData() != null) {
            builder.setLatestIpData(toIpEntry(detail.latestIPData()));
        }
        if (detail.lastServer() != null) {
            builder.setLastServer(detail.lastServer());
        }
        return builder.build();
    }

    static PlayerNotesPageResponse toNotesPage(PlayerNotesPage page) {
        PlayerNotesPageResponse.Builder builder = PlayerNotesPageResponse.newBuilder()
            .setNextCursor(nullToEmpty(page.nextCursor()));
        page.notes().forEach(note -> builder.addNotes(toBackendNoteEntry(note)));
        return builder.build();
    }

    static PlayerPunishmentsPageResponse toPunishmentsPage(PlayerPunishmentsPage page) {
        PlayerPunishmentsPageResponse.Builder builder = PlayerPunishmentsPageResponse.newBuilder()
            .setNextCursor(nullToEmpty(page.nextCursor()));
        page.punishments().forEach(punishment -> builder.addPunishments(toPunishment(punishment)));
        return builder.build();
    }

    static gg.modl.proto.modl.v1.PunishmentResponse toPunishment(PunishmentResponse punishment) {
        gg.modl.proto.modl.v1.PunishmentResponse.Builder builder = gg.modl.proto.modl.v1.PunishmentResponse.newBuilder()
            .setId(nullToEmpty(punishment.id()))
            .setType(nullToEmpty(punishment.type()))
            .setTypeOrdinal(punishment.typeOrdinal())
            .setIssuerName(nullToEmpty(punishment.issuerName()))
            .setIsAppealable(punishment.isAppealable())
            .setActive(punishment.active())
            .setUnstarted(punishment.unstarted())
            .setSilent(punishment.silent())
            .setAutomatedConfirmed(punishment.automatedReview().confirmed())
            .setAwaitingConfirmation(punishment.automatedReview().awaitingConfirmation());

        if (punishment.issued() != null) {
            builder.setIssued(punishment.issued().toEpochMilli());
        }
        if (punishment.started() != null) {
            builder.setStarted(punishment.started().toEpochMilli());
        }
        if (punishment.reason() != null) {
            builder.setReason(punishment.reason());
        }
        if (punishment.severity() != null) {
            builder.setSeverity(punishment.severity());
        }
        if (punishment.status() != null) {
            builder.setStatus(punishment.status());
        }
        if (punishment.expires() != null) {
            builder.setExpires(punishment.expires().toEpochMilli());
        }
        if (punishment.playerUuid() != null) {
            builder.setPlayerUuid(punishment.playerUuid());
        }
        if (punishment.playerUsername() != null) {
            builder.setPlayerUsername(punishment.playerUsername());
        }
        if (punishment.altBlocking() != null) {
            builder.setAltBlocking(punishment.altBlocking());
        }
        if (punishment.statWiping() != null) {
            builder.setStatWiping(punishment.statWiping());
        }
        if (punishment.effectiveCategory() != null) {
            builder.setEffectiveCategory(punishment.effectiveCategory());
        }
        if (punishment.duration() != null) {
            builder.setDuration(punishment.duration());
        }

        punishment.modifications().forEach(modification -> builder.addModifications(toModification(modification)));
        punishment.notes().forEach(note -> builder.addNotes(toPunishmentNote(note)));
        punishment.evidence().forEach(evidence -> builder.addEvidence(toEvidence(evidence)));
        if (punishment.attachedTicketIds() != null) {
            builder.addAllAttachedTicketIds(punishment.attachedTicketIds());
        }
        builder.addAllChannels(MuteChannelProtos.of(punishment.mute().channels()));
        setOptionalBoolean(builder::setVoiceMute, punishment.mute().voiceChoice());
        return builder.build();
    }

    static PunishmentSearchResultsResponse toPunishmentSearchResults(List<PunishmentSearchResult> results) {
        PunishmentSearchResultsResponse.Builder builder = PunishmentSearchResultsResponse.newBuilder();
        results.forEach(result -> builder.addResults(toPunishmentSearchResult(result)));
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.PunishmentSearchResult toPunishmentSearchResult(PunishmentSearchResult result) {
        gg.modl.proto.modl.v1.PunishmentSearchResult.Builder builder = gg.modl.proto.modl.v1.PunishmentSearchResult.newBuilder()
            .setId(nullToEmpty(result.id()))
            .setTypeOrdinal(result.typeOrdinal())
            .setStatus(nullToEmpty(result.status()));
        ProtoMapperSupport.setOptionalString(builder::setPlayerName, result.playerName());
        ProtoMapperSupport.setOptionalTimestamp(builder::setIssued, result.issued());
        return builder.build();
    }

    static PanelLinkedAccountsResponse toLinkedAccounts(List<LinkedAccountResponse> accounts) {
        PanelLinkedAccountsResponse.Builder builder = PanelLinkedAccountsResponse.newBuilder();
        accounts.forEach(account -> builder.addLinkedAccounts(toLinkedAccount(account)));
        return builder.build();
    }

    static PanelLinkedBansResponse toLinkedBans(List<LinkedBanView> linkedBans) {
        PanelLinkedBansResponse.Builder builder = PanelLinkedBansResponse.newBuilder();
        for (LinkedBanView entry : linkedBans) {
            builder.addLinkedBans(PanelLinkedBanEntry.newBuilder()
                .setPunishmentId(string(entry.punishmentId()))
                .setPlayerUuid(string(entry.playerUuid()))
                .setPlayerName(string(entry.playerName()))
                .setActive(entry.active())
                .build());
        }
        return builder.build();
    }

    static PanelFindAndLinkAccountsResponse toFindAndLinkResult(boolean success, String message) {
        return PanelFindAndLinkAccountsResponse.newBuilder()
            .setSuccess(success)
            .setMessage(nullToEmpty(message))
            .build();
    }

    static PlayerReplaysResponse toPlayerReplays(List<PlayerReplayResponse> replays) {
        PlayerReplaysResponse.Builder builder = PlayerReplaysResponse.newBuilder();
        replays.forEach(replay -> builder.addItems(toPlayerReplay(replay)));
        return builder.build();
    }

    static CreatePunishmentRequest fromCreatePunishment(PanelCreatePunishmentRequest request) {
        List<CreateNoteRequest> notes = request.getNotesList().stream()
            .map(note -> new CreateNoteRequest(note.getText()))
            .toList();
        List<CreateEvidenceRequest> evidence = request.getEvidenceList().stream()
            .map(item -> new CreateEvidenceRequest(
                item.getText(),
                item.hasType() ? item.getType() : null,
                item.hasFileUrl() ? item.getFileUrl() : null,
                item.hasFileName() ? item.getFileName() : null,
                item.hasFileType() ? item.getFileType() : null,
                item.hasFileSize() ? item.getFileSize() : null
            ))
            .toList();
        return new CreatePunishmentRequest(
            null,
            null,
            PunishmentIssuerKind.UNKNOWN,
            request.getTypeOrdinal(),
            notes.isEmpty() ? null : notes,
            evidence.isEmpty() ? null : evidence,
            request.getAttachedTicketIdsList().isEmpty() ? null : List.copyOf(request.getAttachedTicketIdsList()),
            request.hasSeverity() ? request.getSeverity() : null,
            request.hasStatus() ? request.getStatus() : null,
            request.hasData() ? ProtoMapperSupport.structToMap(request.getData()) : null,
            request.hasReason() ? request.getReason() : null,
            request.hasDuration() ? request.getDuration() : null
        );
    }

    @Nullable
    static ReportReplyRequest reportReplyOf(PanelCreatePunishmentRequest request, PunishmentIssuer issuer) {
        if (!request.hasReportReply()) {
            return null;
        }
        PanelReportReply reportReply = request.getReportReply();
        return new ReportReplyRequest(reportReply.getTicketId(),
            PanelTicketProtoMapper.fromAddReplyRequest(reportReply.getReply(), TicketAuthor.of(issuer)));
    }

    static AddModificationRequest fromAddModification(PanelAddModificationRequest request, PunishmentIssuer issuer) {
        PunishmentModificationType type = PunishmentModificationType.fromName(request.getType());
        if (type == null) {
            throw new ValidationException("Unknown modification type", "INVALID_ARGUMENT");
        }
        return new AddModificationRequest(
            type,
            issuer.name(),
            issuer.id(),
            request.hasEffectiveDuration() ? request.getEffectiveDuration() : null,
            request.hasReason() ? request.getReason() : null,
            request.hasAppealTicketId() ? request.getAppealTicketId() : null,
            request.hasAppealReply() ? PanelTicketProtoMapper.fromAddReplyRequest(request.getAppealReply(), TicketAuthor.of(issuer)) : null
        );
    }

    static AddEvidenceRequest fromAddEvidence(PanelAddEvidenceRequest request, PunishmentIssuer issuer) {
        return new AddEvidenceRequest(
            request.hasText() ? request.getText() : null,
            request.getType(),
            issuer.name(),
            issuer.id(),
            request.hasUrl() ? request.getUrl() : null,
            request.hasFileName() ? request.getFileName() : null,
            request.hasFileType() ? request.getFileType() : null,
            request.hasFileSize() ? request.getFileSize() : null
        );
    }

    static ModifyPunishmentTicketsRequest fromModifyTickets(gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest request,
                                                            PunishmentIssuer issuer) {
        return new ModifyPunishmentTicketsRequest(
            request.getAddTicketIdsList().isEmpty() ? null : List.copyOf(request.getAddTicketIdsList()),
            request.getRemoveTicketIdsList().isEmpty() ? null : List.copyOf(request.getRemoveTicketIdsList()),
            request.getModifyAssociatedTickets(),
            issuer.name(),
            issuer.id()
        );
    }

    private static gg.modl.proto.modl.v1.PlayerReplayResponse toPlayerReplay(PlayerReplayResponse replay) {
        gg.modl.proto.modl.v1.PlayerReplayResponse.Builder builder = gg.modl.proto.modl.v1.PlayerReplayResponse.newBuilder()
            .setReplayId(nullToEmpty(replay.replayId()))
            .setTargetUuid(nullToEmpty(replay.targetUuid()))
            .setTargetName(nullToEmpty(replay.targetName()))
            .setMcVersion(nullToEmpty(replay.mcVersion()))
            .setFileSize(replay.fileSize())
            .setStatus(replay.status().id())
            .setReplayUrl(nullToEmpty(replay.replayUrl()));
        if (replay.createdAt() != null) {
            builder.setCreatedAt(replay.createdAt().toEpochMilli());
        }
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.LinkedAccountResponse toLinkedAccount(LinkedAccountResponse account) {
        return gg.modl.proto.modl.v1.LinkedAccountResponse.newBuilder()
            .setMinecraftUuid(nullToEmpty(account.minecraftUuid()))
            .setUsername(nullToEmpty(account.username()))
            .setActiveBans(account.activeBans())
            .setActiveMutes(account.activeMutes())
            .build();
    }

    private static gg.modl.proto.modl.v1.UsernameEntry toUsernameEntry(UsernameEntry username) {
        return gg.modl.proto.modl.v1.UsernameEntry.newBuilder()
            .setUsername(nullToEmpty(username.username()))
            .setDate(username.date() != null ? epochString(username.date()) : "")
            .build();
    }

    private static BackendNoteEntry toBackendNoteEntry(NoteEntry note) {
        return BackendNoteEntry.newBuilder()
            .setId(nullToEmpty(note.getId()))
            .setText(nullToEmpty(note.getText()))
            .setDate(note.getDate() != null ? epochString(note.getDate()) : "")
            .setIssuerName(nullToEmpty(note.getIssuerName()))
            .setIssuerId(nullToEmpty(note.getIssuerId()))
            .setKind(PlayerNoteKindProto.toProto(note.getKind()))
            .build();
    }

    private static gg.modl.proto.modl.v1.VpnStatus toProto(VpnStatus status) {
        return switch (status) {
            case YES -> gg.modl.proto.modl.v1.VpnStatus.VPN_STATUS_YES;
            case NO -> gg.modl.proto.modl.v1.VpnStatus.VPN_STATUS_NO;
            case UNKNOWN -> gg.modl.proto.modl.v1.VpnStatus.VPN_STATUS_UNKNOWN;
        };
    }

    private static gg.modl.proto.modl.v1.IPEntry toIpEntry(IPEntry ip) {
        gg.modl.proto.modl.v1.IPEntry.Builder builder = gg.modl.proto.modl.v1.IPEntry.newBuilder()
            .setProxy(ip.isProxy())
            .setVpnStatus(toProto(ip.getVpnStatus()))
            .setHosting(ip.isHosting())
            .setCrowded(ip.isCrowded())
            .setFirstLogin(ip.getFirstLogin() != null ? epochString(ip.getFirstLogin()) : "");
        if (ip.getIpAddress() != null) {
            builder.setIpAddress(addressValue(ip.getIpAddress()));
        }
        if (ip.getCountry() != null) {
            builder.setCountry(ip.getCountry());
        }
        if (ip.getRegion() != null) {
            builder.setRegion(ip.getRegion());
        }
        if (ip.getAsn() != null) {
            builder.setAsn(ip.getAsn());
        }
        if (ip.getFirstLogin() != null) {
            String lastLogin = epochString(ip.lastSeen());
            builder.addLogins(lastLogin).setLastLogin(lastLogin).setLoginCount(ip.getLoginCount());
        }
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.PunishmentModification toModification(PunishmentModification modification) {
        gg.modl.proto.modl.v1.PunishmentModification.Builder builder = gg.modl.proto.modl.v1.PunishmentModification.newBuilder()
            .setId(nullToEmpty(modification.id()))
            .setType(nullToEmpty(modification.type()))
            .setReason(nullToEmpty(modification.reason()));
        if (modification.date() != null) {
            builder.setDate(modification.date().toEpochMilli());
        }
        if (modification.issuerName() != null) {
            builder.setIssuerName(modification.issuerName());
        }
        if (modification.issuerId() != null) {
            builder.setIssuerId(modification.issuerId());
        }
        if (modification.effectiveDuration() != null) {
            builder.setEffectiveDuration(modification.effectiveDuration());
        }
        if (modification.appealTicketId() != null) {
            builder.setAppealTicketId(modification.appealTicketId());
        }
        if (modification.data() != null) {
            builder.setData(ProtoMapperSupport.legacyStruct(modification.data()));
        }
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.PunishmentNote toPunishmentNote(PunishmentNote note) {
        gg.modl.proto.modl.v1.PunishmentNote.Builder builder = gg.modl.proto.modl.v1.PunishmentNote.newBuilder()
            .setId(nullToEmpty(note.id()))
            .setText(nullToEmpty(note.text()));
        if (note.date() != null) {
            builder.setDate(note.date().toEpochMilli());
        }
        if (note.issuerName() != null) {
            builder.setIssuerName(note.issuerName());
        }
        if (note.issuerId() != null) {
            builder.setIssuerId(note.issuerId());
        }
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.PunishmentEvidence toEvidence(PunishmentEvidence evidence) {
        gg.modl.proto.modl.v1.PunishmentEvidence.Builder builder = gg.modl.proto.modl.v1.PunishmentEvidence.newBuilder()
            .setType(nullToEmpty(evidence.type()));
        if (evidence.text() != null) {
            builder.setText(evidence.text());
        }
        if (evidence.url() != null) {
            builder.setUrl(evidence.url());
        }
        if (evidence.uploadedBy() != null) {
            builder.setUploadedBy(evidence.uploadedBy());
        }
        if (evidence.uploadedById() != null) {
            builder.setUploadedById(evidence.uploadedById());
        }
        if (evidence.uploadedAt() != null) {
            builder.setUploadedAt(evidence.uploadedAt().toEpochMilli());
        }
        if (evidence.fileName() != null) {
            builder.setFileName(evidence.fileName());
        }
        if (evidence.fileType() != null) {
            builder.setFileType(evidence.fileType());
        }
        if (evidence.fileSize() != null) {
            builder.setFileSize(evidence.fileSize());
        }
        return builder.build();
    }

    private static String epochString(Instant date) {
        return Instant.ofEpochMilli(date.toEpochMilli()).toString();
    }

    private static String string(Object value) {
        return value == null ? "" : Objects.toString(value);
    }
}
