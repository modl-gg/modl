package gg.modl.backend.hostedimport.mapping;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.mapping.ImportedIds.IdKind;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.hostedimport.storage.ReplayFileVerdict;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.replay.data.ReplayLabelLimits;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class ReplayMapper {
    private static final int ID_LIMIT = 64;

    private final ImportContext context;
    private final ImportFit fit;
    private final ImportedReplayChecks checks;

    public ReplayMapper(ImportContext context, ImportedReplayChecks checks) {
        this.context = context;
        this.fit = context.fit();
        this.checks = checks;
    }

    public Optional<ImportedReplay> map(ArchiveDocument source) {
        String sourceId = source.id();
        if (sourceId == null) {
            context.issues().skipped(ImportSubject.REPLAYS);
            return Optional.empty();
        }
        MediaStatus status = Optional.ofNullable(source.string("status")).flatMap(MediaStatus::fromId).orElse(null);
        Optional<PlannedObject> object = Optional.ofNullable(source.string("storageKey"))
            .flatMap(context.index().keyPlan()::forOriginalKey);
        Integer formatVersion = null;
        if (status == MediaStatus.COMPLETE && object.isPresent()) {
            PlannedObject replayFile = object.orElseThrow();
            switch (checks.check(replayFile)) {
                case ReplayFileVerdict.Kept kept -> formatVersion = kept.formatVersion();
                case ReplayFileVerdict.Refused refused -> {
                    return refusedFile(sourceId, replayFile, refused);
                }
                case ReplayFileVerdict.Missing missing -> object = Optional.empty();
            }
        }
        boolean complete = formatVersion != null;
        if (!complete && status != MediaStatus.FAILED) {
            context.issues().report(IssueCode.REPLAY_FILE_MISSING, sourceId);
        }
        ReplayDocument replay = new ReplayDocument();
        replay.setId(context.ids().adopt(IdKind.REPLAY, "", sourceId, ID_LIMIT));
        replay.setMcVersion(fit.columnIfPresent(REPLAYS.MC_VERSION, source.text("mcVersion")));
        UUID target = source.uuid("targetUuid");
        replay.setTargetUuid(target == null ? null : target.toString());
        replay.setTargetName(fit.columnIfPresent(REPLAYS.TARGET_NAME, source.text("targetName")));
        replay.setCreatedAt(Objects.requireNonNullElse(source.instant("createdAt"), context.exportTime()));
        replay.setStatus(complete ? MediaStatus.COMPLETE : MediaStatus.FAILED);
        replay.setFormatVersion(formatVersion);
        replay.setStorageKey(object.map(PlannedObject::localKey).orElse(null));
        replay.setFileSize(object.map(planned -> planned.source().size()).orElse(0L));
        replay.setLabels(labels(source.documents("labels")));
        context.issues().imported(ImportSubject.REPLAYS);
        return Optional.of(new ImportedReplay.Stored(replay));
    }

    private Optional<ImportedReplay> refusedFile(String sourceId, PlannedObject replayFile, ReplayFileVerdict.Refused refused) {
        context.issues().report(IssueCode.RECORD_REJECTED, sourceId);
        context.issues().skipped(ImportSubject.REPLAYS);
        String replayKey = refused.replayKey();
        if (replayKey == null) {
            return Optional.empty();
        }
        context.issues().rejected(ImportSubject.FILES, replayFile.source().key());
        return Optional.of(new ImportedReplay.RefusedFile(replayKey));
    }

    private List<ReplayLabel> labels(List<ArchiveDocument> sources) {
        List<ReplayLabel> labels = new ArrayList<>();
        for (ArchiveDocument source : sources.subList(0, Math.min(sources.size(), ReplayLabelLimits.MAX_PLAYERS))) {
            String uuid = fit.cutIfPresent(source.text("uuid"), ReplayLabelLimits.UUID_MAX_LENGTH);
            String verdict = fit.cutIfPresent(source.text("verdict"), ReplayLabelLimits.VERDICT_MAX_LENGTH);
            if (uuid == null || uuid.isBlank() || verdict == null || verdict.isBlank()) {
                continue;
            }
            ReplayLabel label = new ReplayLabel();
            label.setUuid(uuid);
            label.setPlayerName(fit.cutIfPresent(source.text("playerName"), ReplayLabelLimits.PLAYER_NAME_MAX_LENGTH));
            label.setVerdict(verdict);
            label.setConfidence(Math.clamp(Objects.requireNonNullElse(source.longValue("confidence"), 0L),
                ReplayLabelLimits.MIN_CONFIDENCE, ReplayLabelLimits.MAX_CONFIDENCE));
            label.setNotes(fit.cutIfPresent(source.string("notes"), ReplayLabelLimits.NOTES_MAX_LENGTH));
            label.setCheats(cheats(source.documents("cheats")));
            labels.add(label);
        }
        return labels;
    }

    private List<ReplayLabel.CheatDetail> cheats(List<ArchiveDocument> sources) {
        List<ReplayLabel.CheatDetail> cheats = new ArrayList<>();
        for (ArchiveDocument source : sources.subList(0, Math.min(sources.size(), ReplayLabelLimits.MAX_CHEATS))) {
            String type = fit.cutIfPresent(source.text("type"), ReplayLabelLimits.CHEAT_TYPE_MAX_LENGTH);
            if (type == null || type.isBlank()) {
                continue;
            }
            ReplayLabel.CheatDetail cheat = new ReplayLabel.CheatDetail();
            cheat.setType(type);
            List<ReplayLabel.TimeRange> ranges = new ArrayList<>();
            for (ArchiveDocument range : source.documents("timeRanges")) {
                if (ranges.size() >= ReplayLabelLimits.MAX_TIME_RANGES) {
                    break;
                }
                long start = Math.clamp(Objects.requireNonNullElse(range.longValue("startMs"), 0L), 0L, ReplayLabelLimits.MAX_TIME_RANGE_MS);
                long end = Math.clamp(Objects.requireNonNullElse(range.longValue("endMs"), start), start, ReplayLabelLimits.MAX_TIME_RANGE_MS);
                ReplayLabel.TimeRange timeRange = new ReplayLabel.TimeRange();
                timeRange.setStartMs(start);
                timeRange.setEndMs(end);
                ranges.add(timeRange);
            }
            cheat.setTimeRanges(ranges);
            cheats.add(cheat);
        }
        return cheats;
    }
}
