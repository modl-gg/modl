package gg.modl.backend.storage.service;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerDataUtils;
import gg.modl.backend.punishment.data.UploadedEvidenceItem;
import gg.modl.backend.punishment.service.PunishmentEvidenceService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.dto.request.EvidenceConfirmUploadRequest;
import gg.modl.backend.storage.dto.request.EvidenceItemRequest;
import gg.modl.backend.storage.dto.request.EvidencePresignUploadRequest;
import gg.modl.backend.storage.dto.request.SubmitEvidenceRequest;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.repository.StorageFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EvidenceUploadService {
    public static final String TOKEN_INVALID_CODE = "EVIDENCE_TOKEN_INVALID";
    public static final String KEY_MISMATCH_CODE = "UPLOAD_KEY_MISMATCH";
    public static final String URL_INVALID_CODE = "EVIDENCE_URL_INVALID";
    private static final String UNKNOWN_ISSUER_ACCOUNT = "console";
    private static final String UNKNOWN_PLAYER = "Unknown";

    private final EvidenceUploadTokenService tokenService;
    private final EvidenceUploadAllowance uploadAllowance;
    private final PlayerRepository playerRepository;
    private final IssuerNameResolver issuerNames;
    private final InstanceContext instanceContext;
    private final MediaValidationService validationService;
    private final PunishmentEvidenceService punishmentEvidenceService;
    private final StorageMetadataService storageMetadataService;
    private final UploadOrchestrationService uploadOrchestrationService;
    private final StoredObjectUrlResolver storedObjectUrlResolver;
    private final ObjectStorage objectStorage;
    private final UnitOfWork unitOfWork;

    public TokenInfo validateToken(String token) {
        AuthorizedUpload upload = authorize(token);
        EvidenceUploadTokenService.UploadToken uploadToken = upload.token();
        String playerName = playerRepository.findByMinecraftUuid(UuidUtils.normalize(uploadToken.playerUuid()), PlayerParts.USERNAMES)
            .map(player -> PlayerDataUtils.extractLatestUsername(player.getUsernames()))
            .orElse(UNKNOWN_PLAYER);
        return new TokenInfo(uploadToken.punishmentId(), playerName,
            issuerNames.resolve(uploadToken.issuerId(), uploadToken.issuerName(), upload.server()),
            validationService.maxUploadBytes(MediaCategory.EVIDENCE));
    }

    public PresignUploadResponse presignUpload(String token, EvidencePresignUploadRequest request) {
        AuthorizedUpload upload = authorize(token);
        return uploadAllowance.grant(upload.token(), () -> uploadOrchestrationService.presign(
            new UploadOrchestrationService.UploadPresignRequest(
                MediaCategory.EVIDENCE.uploadType(),
                request.fileName(),
                request.contentType(),
                request.fileSize(),
                upload.token().punishmentId(),
                new Uploader.Staff(accountOf(upload.token()))
            )));
    }

    private static String accountOf(EvidenceUploadTokenService.UploadToken token) {
        return Objects.requireNonNullElse(token.issuerId(), UNKNOWN_ISSUER_ACCOUNT);
    }

    public UploadResponse confirmUpload(String token, EvidenceConfirmUploadRequest request) {
        AuthorizedUpload upload = authorize(token);
        if (!ownsKey(upload, request.key())) {
            throw new ForbiddenException("Upload key does not belong to this evidence token", KEY_MISMATCH_CODE);
        }
        return uploadOrchestrationService.confirm(upload.server(), request.key());
    }

    public void submitEvidence(String token, SubmitEvidenceRequest request) {
        AuthorizedUpload upload = authorize(token);
        List<EvidenceItemRequest> items = request.evidence();
        List<String> keys = new ArrayList<>(items.size());
        for (EvidenceItemRequest item : items) {
            keys.add(storedObjectUrlResolver.keyOf(item.url()).filter(candidate -> ownsKey(upload, candidate))
                .orElseThrow(EvidenceUploadService::invalidUrl));
        }

        unitOfWork.write(() -> attachEvidence(upload, items, keys));
    }

    private void attachEvidence(AuthorizedUpload upload, List<EvidenceItemRequest> items, List<String> keys) {
        EvidenceUploadTokenService.UploadToken token = upload.token();
        if (tokenService.validateToken(token.token()) == null) {
            throw invalidToken();
        }
        Map<String, StorageFile> confirmedFiles = storageMetadataService.findConfirmedFiles(upload.server(), keys);
        List<UploadedEvidenceItem> evidenceItems = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            StorageFile file = confirmedFiles.get(keys.get(i));
            if (file == null) {
                throw invalidUrl();
            }
            evidenceItems.add(new UploadedEvidenceItem(objectStorage.publicUrl(keys.get(i)), items.get(i).fileName(),
                file.contentType(), file.size()));
        }

        punishmentEvidenceService.addUploadedEvidence(
            upload.server(),
            token.punishmentId(),
            token.issuerName(),
            token.issuerId(),
            evidenceItems
        ).requireFound();
        if (!tokenService.invalidateToken(token.token())) {
            throw new ConcurrentUpdateException("Another submission used the evidence upload token");
        }
    }

    private AuthorizedUpload authorize(String token) {
        EvidenceUploadTokenService.UploadToken uploadToken = tokenService.validateToken(token);
        if (uploadToken == null) {
            throw invalidToken();
        }
        return new AuthorizedUpload(instanceContext.instance(), uploadToken);
    }

    private static ResourceNotFoundException invalidToken() {
        return new ResourceNotFoundException("Invalid or expired upload token", TOKEN_INVALID_CODE);
    }

    private static ValidationException invalidUrl() {
        return new ValidationException("Invalid evidence URL", URL_INVALID_CODE);
    }

    private boolean ownsKey(AuthorizedUpload upload, String key) {
        return validationService.isKeyInNamespace(key) && key.startsWith(upload.evidencePrefix());
    }

    private record AuthorizedUpload(Server server, EvidenceUploadTokenService.UploadToken token) {
        String evidencePrefix() {
            return StorageNamespace.KEY_PREFIX + MediaCategory.EVIDENCE.uploadType() + "/" + token.punishmentId() + "/";
        }
    }

    public record TokenInfo(String punishmentId, String playerName, String issuerName, long maxUploadBytes) {
    }
}
