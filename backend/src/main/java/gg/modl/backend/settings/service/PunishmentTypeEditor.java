package gg.modl.backend.settings.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.service.MuteRuleChangePublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.server.service.ServerTimestampService;
import gg.modl.backend.settings.data.CustomPunishmentCategory;
import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.settings.data.DurationDetail;
import gg.modl.backend.settings.data.PunishmentCategory;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.VoiceScope;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PunishmentTypeEditor {
    public static final String CATEGORY_INVALID = "PUNISHMENT_TYPE_CATEGORY_INVALID";
    public static final String CORE_NOT_DELETABLE = "PUNISHMENT_TYPE_CORE_NOT_DELETABLE";
    public static final String DURATION_INVALID = "PUNISHMENT_TYPE_DURATION_INVALID";
    public static final String NOT_CONFIGURABLE = "PUNISHMENT_TYPE_NOT_CONFIGURABLE";
    public static final String NOT_FOUND = "PUNISHMENT_TYPE_NOT_FOUND";

    private final PunishmentTypeCatalog catalog;
    private final ServerTimestampService serverTimestampService;
    private final UnitOfWork unitOfWork;
    private final AIModerationSettingsService aiModerationSettings;
    private final MuteRuleChangePublisher muteRuleChanges;

    public void seedDefaultTypes(Server server) {
        unitOfWork.write(() -> {
            settle(server, catalog.seed());
        });
    }

    public List<PunishmentType> resetToDefaults(Server server) {
        return replace(server, current -> DefaultPunishmentTypes.getAll()).after();
    }

    public PunishmentType createPunishmentType(Server server, PunishmentType newType) {
        String name = newType.getName();
        if (name == null || name.isBlank()) {
            throw new ValidationException("A punishment type name is required");
        }
        PunishmentType unnumbered = withVoiceScopeOnForMutes(withEnforceableDurations(newType.toBuilder().id(null).ordinal(null).customizable(true)
            .category(customCategory(newType.getCategory())).build()));
        return replace(server, current -> {
            PunishmentTypeNames.requireUnused(current, name, null);
            return Stream.concat(current.stream(), Stream.of(unnumbered)).toList();
        }).after().getLast();
    }

    public PunishmentType updatePunishmentType(Server server, int ordinal, PunishmentType requested) {
        if (ordinal == PunishmentCategory.MIN_CORE_ORDINAL || ordinal == PunishmentCategory.MAX_CORE_ORDINAL) {
            throw new ValidationException("Kick and Blacklist punishment types cannot be configured", NOT_CONFIGURABLE);
        }
        return unitOfWork.write(() -> {
            PunishmentTypeChange change = catalog.replace(current -> current.stream()
                .map(type -> Objects.equals(type.getOrdinal(), ordinal) ? updated(current, type, requested) : type)
                .toList());
            PunishmentType saved = change.current(ordinal).orElseThrow(PunishmentTypeEditor::notFound);
            settle(server, change);
            return saved;
        });
    }

    public boolean deletePunishmentType(Server server, int ordinal) {
        if (ordinal <= PunishmentCategory.MAX_CORE_ORDINAL) {
            throw new ValidationException("Cannot delete core administrative punishment types", CORE_NOT_DELETABLE);
        }
        return replace(server, current -> current.stream()
            .filter(type -> !Objects.equals(type.getOrdinal(), ordinal))
            .toList())
            .previous(ordinal)
            .isPresent();
    }

    private PunishmentTypeChange replace(Server server, Function<List<PunishmentType>, List<PunishmentType>> change) {
        return unitOfWork.write(() -> {
            PunishmentTypeChange replaced = catalog.replace(change);
            settle(server, replaced);
            return replaced;
        });
    }

    private void settle(Server server, PunishmentTypeChange change) {
        if (change.written()) {
            aiModerationSettings.forgetPunishmentTypes(server, change.removedOrdinals());
            serverTimestampService.updatePunishmentTypesTimestamp(server);
            if (change.changesVoiceScope()) {
                muteRuleChanges.afterCommit(server);
            }
        }
    }

    private static PunishmentType updated(List<PunishmentType> current, PunishmentType existing, PunishmentType requested) {
        if (existing.isCustomizable()) {
            String name = requested.getName();
            if (name != null && !name.isBlank() && !name.equals(existing.getName())) {
                PunishmentTypeNames.requireUnused(current, name, existing.getOrdinal());
            }
            return withVoiceScopeOnForMutes(withEnforceableDurations(requested.toBuilder()
                .id(existing.getId())
                .ordinal(existing.getOrdinal())
                .customizable(true)
                .name(name == null || name.isBlank() ? existing.getName() : name)
                .category(customCategory(requested.getCategory()))
                .voiceScope(requestedVoiceScope(existing, requested))
                .build()));
        }
        return withVoiceScopeOnForMutes(existing.toBuilder()
            .staffDescription(requested.getStaffDescription())
            .playerDescription(requested.getPlayerDescription())
            .appealable(requested.getAppealable())
            .appealForm(requested.getAppealForm())
            .durations(requested.getDurations())
            .points(requested.getPoints())
            .singleSeverityPunishment(requested.getSingleSeverityPunishment())
            .singleSeverityDurations(requested.getSingleSeverityDurations())
            .singleSeverityPoints(requested.getSingleSeverityPoints())
            .canBeAltBlocking(requested.getCanBeAltBlocking())
            .canBeStatWiping(requested.getCanBeStatWiping())
            .permanentUntilSkinChange(requested.getPermanentUntilSkinChange())
            .permanentUntilUsernameChange(requested.getPermanentUntilUsernameChange())
            .voiceScope(requestedVoiceScope(existing, requested))
            .build());
    }

    private static @Nullable VoiceScope requestedVoiceScope(PunishmentType existing, PunishmentType requested) {
        return requested.getVoiceScope() != null ? requested.getVoiceScope() : existing.getVoiceScope();
    }

    private static PunishmentType withVoiceScopeOnForMutes(PunishmentType type) {
        return type.producesMutes() ? type : type.toBuilder().voiceScope(null).build();
    }

    private static PunishmentType withEnforceableDurations(PunishmentType type) {
        if (!type.durationsInEffect().stream().allMatch(DurationDetail::hasEnforceableLength)) {
            throw new ValidationException("A mute or ban needs a duration of at least 1", DURATION_INVALID);
        }
        return type;
    }

    private static String customCategory(@Nullable String category) {
        return CustomPunishmentCategory.of(category)
            .map(CustomPunishmentCategory::storedName)
            .orElseThrow(() -> new ValidationException("A custom punishment type is either Social or Gameplay", CATEGORY_INVALID));
    }

    public static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Punishment type not found", NOT_FOUND);
    }
}
