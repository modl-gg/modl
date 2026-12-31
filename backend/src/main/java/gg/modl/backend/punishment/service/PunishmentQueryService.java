package gg.modl.backend.punishment.service;

import gg.modl.backend.appeal.service.AppealRules;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentDataView;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.dto.response.PunishmentPreviewView;
import gg.modl.backend.punishment.dto.response.AutomatedReview;
import gg.modl.backend.punishment.dto.response.PunishmentResponse;
import gg.modl.backend.punishment.dto.response.PunishmentSearchResult;
import gg.modl.backend.punishment.dto.response.AppealEligibility;
import gg.modl.backend.punishment.dto.response.AppealInfoView;
import gg.modl.backend.punishment.dto.response.LinkedBanView;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.repository.PunishmentSearchRow;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.punishment.enforcement.OffenderLevel;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettings;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.storage.service.EvidenceUploadTokenService;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import gg.modl.backend.punishment.enforcement.MuteChannelResolver;
import gg.modl.backend.punishment.enforcement.MuteChannelRules;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.view.IssuerAttribution;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.MinecraftPunishmentViews;
import gg.modl.backend.punishment.view.PunishmentMapper;

@Service
@RequiredArgsConstructor
public class PunishmentQueryService {
    private static final int RECENT_VIEW_LIMIT = 100;
    private static final int SEARCH_SCAN_LIMIT = 500;
    private static final int SEARCH_RESULT_LIMIT = 20;
    private static final long PERMANENT_DURATION = -1L;
    private static final String NOT_STARTED_MESSAGE =
        "This punishment has not been started yet and cannot be appealed at this time.";

    private final Clock clock;
    private final PlayerRepository playerRepository;
    private final PunishmentRepository punishmentRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final OffenderThresholdSettingsService thresholdSettingsService;
    private final PunishmentDurationCalculator durationCalculator;
    private final EvidenceUploadTokenService evidenceUploadTokenService;
    private final IssuerNameResolver issuerNameResolver;
    private final TicketRepository ticketRepository;
    private final StoredMediaLinks mediaLinks;
    private final MinecraftPunishmentViews punishmentViews;
    private final MuteChannelRules muteChannelRules;
    private final AppealRules appealRules;

    public List<PunishmentResponse> getPlayerPunishmentResponses(Server server, Player player) {
        return toPunishmentResponses(server, player.getPunishments());
    }

    private List<PunishmentResponse> toPunishmentResponses(Server server, List<Punishment> punishments) {
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server, punishments);
        MuteChannelResolver channels = channelsOf(server);
        return punishments.stream()
            .map(punishment -> buildPunishmentResponse(server, punishment, null, resolvedIssuers, channels))
            .toList();
    }

    private PunishmentResponse toPunishmentResponseWithPlayer(Server server, PunishmentRecord found) {
        return buildPunishmentResponse(server, found.punishment(), found,
            issuerNameResolver.resolveForPunishments(server, List.of(found.punishment())), channelsOf(server));
    }

    private MuteChannelResolver channelsOf(Server server) {
        return muteChannelRules.forRequest(PunishmentTypeLookup.of(server, punishmentTypeService));
    }

    private PunishmentResponse buildPunishmentResponse(Server server, Punishment punishment, @Nullable PunishmentRecord owner,
                                                       Map<String, String> resolvedIssuers, MuteChannelResolver channels) {
        PunishmentDataView data = punishment.data();
        boolean active = statusCalculator.isPunishmentActive(punishment);
        Instant expires = statusCalculator.getEffectiveExpiry(punishment);

        String playerUuid = owner != null ? owner.playerMinecraftUuid() : null;
        String playerUsername = owner != null ? owner.playerUsername() : null;

        int ordinal = punishment.getTypeOrdinal();

        String effectiveCategory = statusCalculator.getEffectiveCategory(punishment).displayName();

        return new PunishmentResponse(
            punishment.getId(),
            punishmentTypeService.getPunishmentTypeName(server, ordinal),
            ordinal,
            PunishmentMapper.issuerLabel(punishment, resolvedIssuers),
            punishment.getIssued(),
            punishment.getStarted(),
            punishmentTypeService.isAppealable(server, ordinal),
            data.reason(),
            data.severity(),
            data.asMap() != null ? resolveOffenderStatus(data) : null,
            active,
            expires,
            playerUuid,
            playerUsername,
            data.asMap() != null ? data.altBlocking() : null,
            data.asMap() != null ? data.wipeAfterExpiry() : null,
            data.silent(),
            effectiveCategory,
            resolveModifications(punishment.getModifications(), resolvedIssuers),
            resolveNotes(punishment.getNotes(), resolvedIssuers),
            resolveEvidence(punishment.getEvidence(), resolvedIssuers),
            punishment.getAttachedTicketIds(),
            data.duration(),
            data.isUnstarted(),
            AutomatedReview.of(punishment),
            channels.standing(punishment)
        );
    }

    private static @Nullable String resolveOffenderStatus(PunishmentDataView data) {
        String status = data.status();
        if (status != null
            && !PunishmentStatus.UNSTARTED.equals(status)
            && !PunishmentStatus.PARDONED.equals(status)) {
            return status;
        }
        String offenseLevel = data.offenseLevel();
        if (offenseLevel != null) {
            return switch (offenseLevel.toLowerCase(Locale.ROOT)) {
                case "first" -> "low";
                default -> offenseLevel;
            };
        }
        return null;
    }

    public static Set<String> collectIssuerIds(Punishment punishment) {
        Set<String> ids = new HashSet<>();
        if (punishment.getIssuerId() != null) {
            ids.add(punishment.getIssuerId());
        }
        for (PunishmentModification m : punishment.getModifications()) {
            if (m.issuerId() != null) {
                ids.add(m.issuerId());
            }
        }
        for (PunishmentNote n : punishment.getNotes()) {
            if (n.issuerId() != null) {
                ids.add(n.issuerId());
            }
        }
        for (PunishmentEvidence e : punishment.getEvidence()) {
            if (e.uploadedById() != null) {
                ids.add(e.uploadedById());
            }
        }
        return ids;
    }

    private static List<PunishmentModification> resolveModifications(List<PunishmentModification> modifications, Map<String, String> resolvedIssuers) {
        return modifications.stream().map(m -> new PunishmentModification(
            m.id(), m.type(), m.date(),
            PunishmentMapper.resolveEntryIssuer(m.issuerId(), m.issuerName(), resolvedIssuers),
            m.issuerId(), m.reason(), m.effectiveDuration(), m.appealTicketId(), m.data()
        )).toList();
    }

    private static List<PunishmentNote> resolveNotes(List<PunishmentNote> notes, Map<String, String> resolvedIssuers) {
        return notes.stream().map(n -> new PunishmentNote(
            n.id(), n.text(), n.date(),
            PunishmentMapper.resolveEntryIssuer(n.issuerId(), n.issuerName(), resolvedIssuers),
            n.issuerId()
        )).toList();
    }

    private List<PunishmentEvidence> resolveEvidence(List<PunishmentEvidence> evidence, Map<String, String> resolvedIssuers) {
        return evidence.stream().map(e -> new PunishmentEvidence(
            mediaLinks.inTextIfPresent(e.text()), mediaLinks.inTextIfPresent(e.url()), e.type(),
            PunishmentMapper.resolveEntryIssuer(e.uploadedById(), e.uploadedBy(), resolvedIssuers),
            e.uploadedById(), e.uploadedAt(), e.fileName(), e.fileType(), e.fileSize()
        )).toList();
    }

    public Optional<PunishmentView> getMinecraftPunishmentById(Server server, String punishmentId) {
        return punishmentRepository.findById(punishmentId)
            .map(found -> toPunishmentViews(server, List.of(found)).getFirst());
    }

    public List<PunishmentView> getRecentPunishments(Server server, int hours) {
        Instant cutoff = clock.instant().minus(Duration.ofHours(hours));
        return toPunishmentViews(server, punishmentRepository.findRecent(cutoff, RECENT_VIEW_LIMIT));
    }

    private List<PunishmentView> toPunishmentViews(Server server, List<PunishmentRecord> records) {
        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server,
            records.stream().map(PunishmentRecord::punishment).toList());
        Function<Punishment, PunishmentView> views = punishmentViews.forRequest(types, resolvedIssuers);
        return records.stream()
            .map(found -> views.apply(found.punishment()).withPlayer(found.playerMinecraftUuid(), found.playerUsername()))
            .toList();
    }

    public List<PunishmentSearchResult> searchPunishments(Server server, String searchQuery, boolean activeOnly) {
        Instant now = clock.instant();
        Map<String, SearchCandidate> candidates = new LinkedHashMap<>();
        Stream.of(exactIdMatch(searchQuery), exactPlayerMatches(searchQuery), recentCandidates())
            .flatMap(List::stream)
            .filter(candidate -> !activeOnly || candidate.row().isActiveAt(now))
            .forEach(candidate -> candidates.putIfAbsent(candidate.row().id(), candidate));
        if (candidates.isEmpty()) {
            return List.of();
        }

        Set<String> issuerIds = new HashSet<>();
        candidates.values().forEach(candidate -> {
            if (candidate.row().issuerId() != null) {
                issuerIds.add(candidate.row().issuerId());
            }
        });
        Map<String, String> resolvedIssuers = issuerNameResolver.batchResolve(issuerIds, server);
        String needle = searchQuery.toLowerCase(Locale.ROOT);
        return candidates.values().stream()
            .filter(candidate -> matchesSearch(candidate, needle, resolvedIssuers))
            .limit(SEARCH_RESULT_LIMIT)
            .map(candidate -> new PunishmentSearchResult(
                candidate.row().id(),
                candidate.row().playerUsername(),
                candidate.row().typeOrdinal(),
                candidate.row().isActiveAt(now) ? "Active" : "Inactive",
                candidate.row().issued()))
            .toList();
    }

    private List<SearchCandidate> exactIdMatch(String searchQuery) {
        return punishmentRepository.findSearchRow(searchQuery).map(row -> new SearchCandidate(row, false)).stream().toList();
    }

    private List<SearchCandidate> exactPlayerMatches(String searchQuery) {
        return playerRepository.findByUsernameIgnoreCase(searchQuery)
            .map(player -> punishmentRepository.findSearchRowsOfPlayer(player.getId()).stream()
                .map(row -> new SearchCandidate(row, true))
                .toList())
            .orElseGet(List::of);
    }

    private List<SearchCandidate> recentCandidates() {
        return punishmentRepository.findRecentSearchRows(SEARCH_SCAN_LIMIT).stream()
            .map(row -> new SearchCandidate(row, false))
            .toList();
    }

    private static boolean matchesSearch(SearchCandidate candidate, String needle, Map<String, String> resolvedIssuers) {
        PunishmentSearchRow row = candidate.row();
        String issuer = IssuerAttribution.label(row.issuerKind(), row.issuerId(), row.issuerName(), resolvedIssuers);
        return candidate.ownerMatched()
            || containsIgnoreCase(row.id(), needle)
            || containsIgnoreCase(row.playerUsername(), needle)
            || containsIgnoreCase(issuer, needle)
            || containsIgnoreCase(row.reason(), needle);
    }

    private static boolean containsIgnoreCase(@Nullable String value, String lowerCaseNeedle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerCaseNeedle);
    }

    public List<LinkedBanView> getLinkedBansForParent(Server server, String parentPunishmentId) {
        return punishmentRepository.findLinkedBans(parentPunishmentId).stream()
            .filter(linkedBan -> linkedBan.punishment().getTypeOrdinal() == Punishment.LINKED_BAN_TYPE_ORDINAL)
            .map(linkedBan -> new LinkedBanView(
                linkedBan.punishment().getId(),
                linkedBan.playerMinecraftUuid(),
                linkedBan.playerUsername(),
                statusCalculator.isPunishmentActive(linkedBan.punishment())))
            .toList();
    }

    public PunishmentPreviewView previewPunishment(Server server, String playerUuid, int typeOrdinal) {
        return previewPunishment(server, playerUuid, typeOrdinal, null);
    }

    public PunishmentPreviewView previewPunishment(Server server, String playerUuid, int typeOrdinal,
                                                   @Nullable String selectedOffenseLevel) {
        Player player = playerRepository.findByMinecraftUuid(UuidUtils.normalize(playerUuid)).orElse(null);
        if (player == null) {
            return PunishmentPreviewView.error("Player not found");
        }

        PunishmentType punishmentType = punishmentTypeService.getPunishmentTypeByOrdinal(server, typeOrdinal).orElse(null);
        if (punishmentType == null) {
            return PunishmentPreviewView.error("Punishment type not found");
        }

        OffenderThresholdSettings thresholds = thresholdSettingsService.getThresholdSettings(server);
        PlayerStatusCalculator.PlayerStatus currentStatus = statusCalculator.calculateStatus(server,
            punishmentRepository.findByPlayer(player.getId()));

        OffenderLevel historyLevel = OffenseLevels.fromHistory(thresholds, currentStatus, punishmentType);
        OffenderLevel selectedLevel = OffenseLevels.levelOf(selectedOffenseLevel);
        OffenderLevel offenseLevel = selectedLevel != null ? selectedLevel : historyLevel;

        PunishmentPreviewView.PunishmentPreviewViewBuilder builder = PunishmentPreviewView.builder()
            .status(200)
            .success(true)
            .offenderStatus(historyLevel.statusName())
            .socialStatus(currentStatus.social().displayName())
            .gameplayStatus(currentStatus.gameplay().displayName())
            .socialPoints(currentStatus.socialPoints())
            .gameplayPoints(currentStatus.gameplayPoints())
            .singleSeverityPunishment(punishmentType.isSingleSeverityPunishment())
            .permanentUntilUsernameChange(punishmentType.isPermanentUntilUsernameChange())
            .permanentUntilSkinChange(punishmentType.isPermanentUntilSkinChange())
            .canBeAltBlocking(punishmentType.isCanBeAltBlocking())
            .canBeStatWiping(punishmentType.isCanBeStatWiping())
            .category(punishmentType.getCategory());

        if (punishmentType.isSingleSeverityPunishment()
            || punishmentType.isPermanentUntilUsernameChange()
            || punishmentType.isPermanentUntilSkinChange()) {
            builder.singleSeverity(buildSeverityPreview(punishmentType, "regular", offenseLevel, currentStatus, thresholds));
        } else {
            builder.lenient(buildSeverityPreview(punishmentType, "low", offenseLevel, currentStatus, thresholds));
            builder.regular(buildSeverityPreview(punishmentType, "regular", offenseLevel, currentStatus, thresholds));
            builder.aggravated(buildSeverityPreview(punishmentType, "severe", offenseLevel, currentStatus, thresholds));
        }

        return builder.build();
    }

    private PunishmentPreviewView.Severity buildSeverityPreview(PunishmentType type, String severity, OffenderLevel offenseLevel,
                                                                PlayerStatusCalculator.PlayerStatus currentStatus,
                                                                OffenderThresholdSettings thresholds) {
        PunishmentDurationCalculator.DerivedLength length = durationCalculator.derive(type, severity, offenseLevel);
        long durationMs = Objects.requireNonNullElse(length.duration(), length.permanent() ? PERMANENT_DURATION : 0L);
        PlayerStatusCalculator.PlayerStatus newStatus = statusCalculator.withPointsOf(currentStatus, type, severity, thresholds);
        return PunishmentPreviewView.Severity.builder()
            .severity(severity)
            .points(type.getPointsForSeverity(severity))
            .durationMs(durationMs)
            .durationFormatted(PunishmentMapper.formatDuration(durationMs, length.permanent()))
            .punishmentType(length.kind())
            .permanent(length.permanent())
            .newSocialStatus(newStatus.social().displayName())
            .newGameplayStatus(newStatus.gameplay().displayName())
            .newSocialPoints(newStatus.socialPoints())
            .newGameplayPoints(newStatus.gameplayPoints())
            .build();
    }

    public Optional<String> createEvidenceUploadToken(Server server, String punishmentId, @Nullable String issuerName,
                                                      @Nullable String issuerId) {
        return punishmentRepository.findById(punishmentId)
            .map(found -> evidenceUploadTokenService.createToken(server, punishmentId, found.playerMinecraftUuid(),
                PunishmentMapper.storedName(issuerId, issuerName), issuerId));
    }

    public Optional<AppealEligibility> getPublicPunishmentWithAppealEligibility(Server server, String typedPunishmentId) {
        PunishmentRecord found = findAsTyped(typedPunishmentId).orElse(null);
        if (found == null) {
            return Optional.empty();
        }
        if (found.punishment().getStarted() == null) {
            return Optional.of(new AppealEligibility.NotStarted(NOT_STARTED_MESSAGE));
        }

        PunishmentResponse punishment = toPunishmentResponseWithPlayer(server, found);
        List<TicketSummary> appeals = ticketRepository.findAppealSummariesByPunishmentId(punishment.id());
        Map<String, Object> existingAppeal = appeals.stream()
            .filter(appeal -> !appeal.isHidden())
            .max(Comparator.comparing(TicketSummary::getCreatedAt))
            .map(PunishmentQueryService::describeAppeal)
            .orElse(null);

        Map<String, Object> appealForm = punishmentTypeService.getPunishmentTypeByOrdinal(server, punishment.typeOrdinal())
            .map(PunishmentType::getAppealForm)
            .filter(form -> form.getFields() != null && !form.getFields().isEmpty())
            .map(SettingsCodec::toDocument)
            .orElse(null);

        return Optional.of(new AppealEligibility.Eligible(new AppealInfoView(
            punishment.id(),
            punishment.type(),
            punishment.issued(),
            punishment.expires(),
            punishment.active(),
            punishment.isAppealable(),
            found.playerMinecraftUuid(),
            existingAppeal,
            appealForm,
            punishment.active() && punishment.isAppealable() && appealRules.allowsAnotherAppeal(server, appeals),
            appealRules.codeRequired(server)
        )));
    }

    private Optional<PunishmentRecord> findAsTyped(String typedPunishmentId) {
        return punishmentRepository.findById(typedPunishmentId)
            .or(() -> punishmentRepository.findById(typedPunishmentId.toUpperCase(Locale.ROOT)));
    }

    private static Map<String, Object> describeAppeal(TicketSummary appeal) {
        Map<String, Object> description = new HashMap<>();
        description.put("id", appeal.getId());
        description.put("submittedDate", appeal.getCreatedAt());
        description.put("status", appeal.getStatus().getId());
        if (appeal.getAppealWorkflowStatus() != null) {
            description.put("appealWorkflowStatus", appeal.getAppealWorkflowStatus().getId());
        }
        description.put("locked", appeal.isLocked());
        return description;
    }

    public PunishmentResponse getPunishmentById(Server server, String punishmentId) {
        PunishmentRecord found = punishmentRepository.findById(punishmentId)
            .orElseThrow(() -> new ResourceNotFoundException("Punishment not found"));
        return toPunishmentResponseWithPlayer(server, found);
    }

    private record SearchCandidate(PunishmentSearchRow row, boolean ownerMatched) {
    }
}
