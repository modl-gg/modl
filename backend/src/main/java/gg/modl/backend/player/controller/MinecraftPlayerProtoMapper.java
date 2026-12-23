package gg.modl.backend.player.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.booleanValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.intValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.legacyStruct;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.longValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalBoolean;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalEpochMillis;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalInt;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalLong;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import com.google.protobuf.Struct;
import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.player.data.punishment.PunishmentDataView;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.dto.response.LinkedAccountsResult;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.dto.response.OnlinePlayerView;
import gg.modl.backend.player.dto.response.OnlinePlayersResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.player.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.player.dto.response.PardonResult;
import gg.modl.backend.player.dto.response.PendingStatWipeView;
import gg.modl.backend.player.dto.response.PlayerAccountView;
import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.PlayerJoinResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerLookupView;
import gg.modl.backend.player.dto.response.PlayerNoteView;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.dto.response.PlayerReportsResult;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.player.service.PlayerNotificationProto;
import gg.modl.backend.player.service.SimplePunishmentProto;
import gg.modl.backend.ticket.controller.MinecraftTicketProtoMapper;
import gg.modl.proto.modl.v1.Account;
import gg.modl.proto.modl.v1.IPEntry;
import gg.modl.proto.modl.v1.LinkedAccountsResponse;
import gg.modl.proto.modl.v1.NoteEntry;
import gg.modl.proto.modl.v1.OnlinePlayersResponse;
import gg.modl.proto.modl.v1.PaginatedNotesResponse;
import gg.modl.proto.modl.v1.PaginatedPunishmentsResponse;
import gg.modl.proto.modl.v1.PardonResponse;
import gg.modl.proto.modl.v1.PendingStatWipe;
import gg.modl.proto.modl.v1.PlayerGetResponse;
import gg.modl.proto.modl.v1.PlayerJoinResponse;
import gg.modl.proto.modl.v1.PlayerLoginCheckResponse;
import gg.modl.proto.modl.v1.PlayerLookupResponse;
import gg.modl.proto.modl.v1.PlayerNameResponse;
import gg.modl.proto.modl.v1.PlayerNoteCreateResponse;
import gg.modl.proto.modl.v1.PlayerProfileResponse;
import gg.modl.proto.modl.v1.PunishmentListEntry;
import gg.modl.proto.modl.v1.PunishmentResponse;
import gg.modl.proto.modl.v1.ReportsResponse;
import gg.modl.proto.modl.v1.SimpleResponse;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import gg.modl.proto.modl.v1.UsernameEntry;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

public final class MinecraftPlayerProtoMapper {
    private MinecraftPlayerProtoMapper() {
    }

    static PlayerLoginCheckResponse toLoginCheckResponse(LoginCheckResult result) {
        PlayerLoginCheckResponse.Builder response = PlayerLoginCheckResponse.newBuilder();
        result.activePunishments().stream()
            .map(SimplePunishmentProto::of)
            .forEach(response::addActivePunishments);
        result.pendingStatWipes().stream()
            .map(MinecraftPlayerProtoMapper::toPendingStatWipe)
            .forEach(response::addPendingStatWipes);
        response.setVoiceExempt(result.voiceExempt());
        Instant firstSeen = result.firstSeen();
        if (firstSeen != null) {
            response.setFirstSeenAt(firstSeen.toEpochMilli());
        }
        return response.build();
    }

    private static void addNotifications(List<PlayerNotificationView> notifications, Consumer<SyncPlayerNotification> typed,
                                         Consumer<Struct> legacy) {
        for (PlayerNotificationView notification : notifications) {
            typed.accept(PlayerNotificationProto.of(notification));
            legacy.accept(legacyStruct(notification.asMap()));
        }
    }

    static PlayerJoinResponse toPlayerJoinResponse(PlayerJoinResult result) {
        PlayerJoinResponse.Builder response = PlayerJoinResponse.newBuilder();
        result.activePunishments().stream()
            .map(SimplePunishmentProto::of)
            .forEach(response::addActivePunishments);
        @SuppressWarnings("deprecation")
        Consumer<Struct> legacyNotifications = response::addPendingNotifications;
        addNotifications(result.pendingNotifications(), response::addPlayerNotifications, legacyNotifications);
        if (result.sessionStartedAt() != null) {
            response.setSessionStartedAt(result.sessionStartedAt().toEpochMilli());
        }
        response.setVoiceExempt(result.voiceExempt());
        return response.build();
    }

    static SimpleResponse toSimpleResponse(boolean success) {
        return SimpleResponse.newBuilder()
            .setSuccess(success)
            .build();
    }

    static OnlinePlayersResponse toOnlinePlayersResponse(OnlinePlayersResult result) {
        OnlinePlayersResponse.Builder response = OnlinePlayersResponse.newBuilder()
            .setStatus(200);

        result.players().stream()
            .map(MinecraftPlayerProtoMapper::toOnlinePlayer)
            .forEach(response::addPlayers);
        setOptionalString(response::setNextCursor, result.nextCursor());

        return response.build();
    }

    static PlayerProfileResponse toPlayerProfileResponse(PlayerAccountView profile) {
        PlayerProfileResponse.Builder response = PlayerProfileResponse.newBuilder()
            .setStatus(200)
            .setProfile(toAccount(profile));

        setOptionalInt(response::setPunishmentCount, profile.punishmentCount());
        setOptionalInt(response::setNoteCount, profile.noteCount());
        return response.build();
    }

    static PlayerGetResponse toPlayerGetResponse(PlayerFetchResult.Found found) {
        return PlayerGetResponse.newBuilder()
            .setStatus(200)
            .setMessage(stringValue(found.message()))
            .setPlayer(toAccount(found.player()))
            .build();
    }

    static PlayerNameResponse toPlayerNameResponse(PlayerFetchResult.Found found) {
        return PlayerNameResponse.newBuilder()
            .setStatus(200)
            .setMessage(stringValue(found.message()))
            .setPlayer(toAccount(found.player()))
            .build();
    }

    static PlayerLookupResponse toPlayerLookupResponse(PlayerLookupResult.Found found) {
        return PlayerLookupResponse.newBuilder()
            .setStatus(200)
            .setMessage(stringValue(found.message()))
            .setData(toPlayerLookupData(found.data()))
            .build();
    }

    static PlayerNoteCreateResponse toPlayerNoteCreateResponse(CreateNoteResult.Created created) {
        return PlayerNoteCreateResponse.newBuilder()
            .setStatus(200)
            .setMessage(stringValue(created.message()))
            .setSuccess(true)
            .build();
    }

    static LinkedAccountsResponse toLinkedAccountsResponse(LinkedAccountsResult.Found found) {
        LinkedAccountsResponse.Builder response = LinkedAccountsResponse.newBuilder()
            .setStatus(200)
            .setPage(intValue(found.page()))
            .setHasMore(booleanValue(found.hasMore()))
            .setTruncated(found.truncated());

        setOptionalInt(response::setTotalCount, found.totalCount());
        found.linkedAccounts().stream()
            .map(MinecraftPlayerProtoMapper::toAccount)
            .forEach(response::addLinkedAccounts);

        return response.build();
    }

    static PaginatedPunishmentsResponse toPaginatedPunishmentsResponse(PaginatedPunishmentsResult.Found found) {
        PaginatedPunishmentsResponse.Builder response = PaginatedPunishmentsResponse.newBuilder()
            .setStatus(200)
            .setTotalCount(found.totalCount())
            .setPage(found.page())
            .setHasMore(found.hasMore());

        found.punishments().stream()
            .map(MinecraftPlayerProtoMapper::toPunishmentListEntry)
            .forEach(response::addPunishments);

        return response.build();
    }

    static PaginatedNotesResponse toPaginatedNotesResponse(PaginatedNotesResult.Found found) {
        PaginatedNotesResponse.Builder response = PaginatedNotesResponse.newBuilder()
            .setStatus(200)
            .setTotalCount(found.totalCount())
            .setPage(found.page())
            .setHasMore(found.hasMore());

        found.notes().stream()
            .map(MinecraftPlayerProtoMapper::toNoteEntry)
            .forEach(response::addNotes);

        return response.build();
    }

    static ReportsResponse toReportsResponse(PlayerReportsResult result) {
        return MinecraftTicketProtoMapper.toReportsResponse(200, result.reports());
    }

    static PardonResponse toPardonResponse(PardonResult.Pardoned pardoned) {
        return PardonResponse.newBuilder()
            .setStatus(200)
            .setSuccess(pardoned.success())
            .setPardonedCount(pardoned.pardonedCount())
            .setMessage(stringValue(pardoned.message()))
            .build();
    }

    private static PendingStatWipe toPendingStatWipe(PendingStatWipeView wipe) {
        return PendingStatWipe.newBuilder()
            .setMinecraftUuid(wipe.minecraftUuid())
            .setUsername(wipe.username())
            .setPunishmentId(wipe.punishmentId())
            .build();
    }

    private static OnlinePlayersResponse.OnlinePlayer toOnlinePlayer(OnlinePlayerView player) {
        return OnlinePlayersResponse.OnlinePlayer.newBuilder()
            .setUuid(player.uuid())
            .setUsername(player.username())
            .setJoinedAt(stringValue(player.joinedAt()))
            .setTotalPlaytimeMs(player.totalPlaytimeMs())
            .build();
    }

    private static Account toAccount(PlayerAccountView account) {
        Account.Builder builder = Account.newBuilder()
            .setId(stringValue(account.id()))
            .setMinecraftUuid(account.minecraftUuid());

        account.usernames().stream()
            .map(MinecraftPlayerProtoMapper::toUsernameEntry)
            .forEach(builder::addUsernames);
        account.notes().stream()
            .map(MinecraftPlayerProtoMapper::toNoteEntry)
            .forEach(builder::addNotes);
        account.ipAddresses().stream()
            .map(MinecraftPlayerProtoMapper::toIpEntry)
            .forEach(builder::addIpAddresses);
        account.punishments().stream()
            .map(MinecraftPlayerProtoMapper::toPunishmentResponse)
            .forEach(builder::addPunishments);
        if (account.data() != null) {
            builder.setData(legacyStruct(account.data()));
        }

        return builder.build();
    }

    private static UsernameEntry toUsernameEntry(PlayerAccountView.Username username) {
        return UsernameEntry.newBuilder()
            .setUsername(username.username())
            .setDate(stringValue(username.date()))
            .build();
    }

    private static NoteEntry toNoteEntry(PlayerNoteView note) {
        NoteEntry.Builder builder = NoteEntry.newBuilder()
            .setText(stringValue(note.text()))
            .setDate(stringValue(note.date()))
            .setIssuerName(stringValue(note.issuerName()))
            .setIssuerId(stringValue(note.issuerId()))
            .setKind(PlayerNoteKindProto.toProto(note.kind()));
        setOptionalString(builder::setId, note.id());
        return builder.build();
    }

    private static IPEntry toIpEntry(PlayerAccountView.Address address) {
        IPEntry.Builder builder = IPEntry.newBuilder()
            .setProxy(address.proxy())
            .setHosting(address.hosting())
            .setFirstLogin(stringValue(address.firstLogin()))
            .setLastLogin(stringValue(address.lastLogin()))
            .setLoginCount(address.loginCount());

        setOptionalString(builder::setCountry, address.country());
        setOptionalString(builder::setRegion, address.region());
        setOptionalString(builder::setAsn, address.asn());
        address.logins().stream()
            .map(ProtoMapperSupport::stringValue)
            .forEach(builder::addLogins);

        return builder.build();
    }

    private static PunishmentResponse toPunishmentResponse(PunishmentView punishment) {
        PunishmentDataView stored = PunishmentDataView.ofMap(punishment.data());
        PunishmentResponse.Builder builder = PunishmentResponse.newBuilder()
            .setId(stringValue(punishment.id()))
            .setType(stringValue(punishment.type()))
            .setTypeOrdinal(punishment.typeOrdinal())
            .setIssuerName(stringValue(punishment.issuerName()))
            .setIssued(longValue(punishment.issued()))
            .setAltBlocking(stored.altBlocking())
            .setStatWiping(stored.wipeAfterExpiry())
            .setUnstarted(stored.isUnstarted())
            .setAutomatedConfirmed(punishment.automatedReview().confirmed())
            .setAwaitingConfirmation(punishment.automatedReview().awaitingConfirmation());

        PunishmentStanding standing = punishment.standing();
        builder.setActive(standing.active()).setIsAppealable(standing.appealable());
        setOptionalEpochMillis(builder::setExpires, standing.expires());
        setOptionalLong(builder::setStarted, punishment.started());
        setOptionalString(builder::setPlayerUuid, punishment.playerUuid());
        setOptionalString(builder::setReason, stored.reason());
        setOptionalString(builder::setSeverity, stored.severity());
        setOptionalString(builder::setStatus, stored.status());
        setOptionalString(builder::setEffectiveCategory, stored.enforcementCategory().displayName());
        punishment.modifications().stream()
            .map(PunishmentEntryProto::accountModification)
            .forEach(builder::addModifications);
        punishment.notes().stream()
            .map(PunishmentEntryProto::accountNote)
            .forEach(builder::addNotes);
        punishment.evidence().stream()
            .map(PunishmentEntryProto::accountEvidence)
            .forEach(builder::addEvidence);
        punishment.attachedTicketIds().forEach(builder::addAttachedTicketIds);
        builder.addAllChannels(MuteChannelProtos.of(standing.mute().channels()));
        setOptionalBoolean(builder::setVoiceMute, standing.mute().voiceChoice());

        return builder.build();
    }

    private static PunishmentListEntry toPunishmentListEntry(PunishmentView punishment) {
        PunishmentListEntry.Builder builder = PunishmentListEntry.newBuilder()
            .setId(stringValue(punishment.id()))
            .setIssuerName(stringValue(punishment.issuerName()))
            .setIssued(longValue(punishment.issued()))
            .setType(stringValue(punishment.type()));

        setOptionalLong(builder::setStarted, punishment.started());
        builder.setTypeOrdinal(punishment.typeOrdinal());

        punishment.modifications().stream()
            .map(PunishmentEntryProto::modification)
            .forEach(builder::addModifications);
        punishment.notes().stream()
            .map(PunishmentEntryProto::note)
            .forEach(builder::addNotes);
        punishment.evidence().stream()
            .map(PunishmentEntryProto::evidence)
            .forEach(builder::addEvidence);
        punishment.attachedTicketIds().forEach(builder::addAttachedTicketIds);

        builder.setData(legacyStruct(punishment.releasedData()));
        builder.addAllChannels(MuteChannelProtos.of(punishment.standing().mute().channels()));
        setOptionalBoolean(builder::setVoiceMute, punishment.standing().mute().voiceChoice());

        return builder.build();
    }

    private static PlayerLookupResponse.PlayerLookupData toPlayerLookupData(PlayerLookupView data) {
        return PlayerLookupResponse.PlayerLookupData.newBuilder()
            .setMinecraftUuid(data.minecraftUuid())
            .setCurrentUsername(stringValue(data.currentUsername()))
            .setFirstSeen(stringValue(data.firstSeen()))
            .setLastSeen(stringValue(data.lastSeen()))
            .setProfileUrl(stringValue(data.profileUrl()))
            .setPunishmentStats(toPlayerLookupPunishmentStats(data.punishmentStats()))
            .setIsOnline(data.isOnline())
            .addAllPreviousUsernames(data.previousUsernames())
            .addAllRecentPunishments(data.recentPunishments().stream()
                .map(MinecraftPlayerProtoMapper::toPlayerLookupRecentPunishment)
                .toList())
            .addAllRecentTickets(data.recentTickets().stream()
                .map(MinecraftPlayerProtoMapper::toPlayerLookupRecentTicket)
                .toList())
            .build();
    }

    private static PlayerLookupResponse.PlayerLookupPunishmentStats toPlayerLookupPunishmentStats(
        PlayerLookupView.PunishmentStats stats) {
        return PlayerLookupResponse.PlayerLookupPunishmentStats.newBuilder()
            .setTotalPunishments(stats.totalPunishments())
            .setActivePunishments(stats.activePunishments())
            .setBans(stats.bans())
            .setMutes(stats.mutes())
            .setKicks(stats.kicks())
            .setWarnings(stats.warnings())
            .build();
    }

    private static PlayerLookupResponse.PlayerLookupRecentPunishment toPlayerLookupRecentPunishment(
        PlayerLookupView.RecentPunishment punishment) {
        return PlayerLookupResponse.PlayerLookupRecentPunishment.newBuilder()
            .setId(punishment.id())
            .setType(stringValue(punishment.type()))
            .setIssuer(punishment.issuer())
            .setIssuedAt(stringValue(punishment.issuedAt()))
            .setExpiresAt(stringValue(punishment.expiresAt()))
            .setIsActive(punishment.isActive())
            .build();
    }

    private static PlayerLookupResponse.PlayerLookupRecentTicket toPlayerLookupRecentTicket(
        PlayerLookupView.RecentTicket ticket) {
        return PlayerLookupResponse.PlayerLookupRecentTicket.newBuilder()
            .setId(ticket.id())
            .setTitle(stringValue(ticket.title()))
            .setCategory(stringValue(ticket.category()))
            .setStatus(stringValue(ticket.status()))
            .setCreatedAt(stringValue(ticket.createdAt()))
            .setLastUpdated(stringValue(ticket.lastUpdated()))
            .build();
    }
}
