package gg.modl.backend.voice.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.KeysetDrainer;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.TrackTranscriptExport.ExportedTranscript;
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class VoiceDataService {
    static final int PAGE_SIZE = 200;
    static final String INDEX_FILE = "index.json";
    static final String LIVE_FILE = "live-voice.json";
    private static final int UNTIL_EXHAUSTED = Integer.MAX_VALUE;
    private static final int MAX_ARCHIVE_READS = 5;

    private final VoiceClipRepository clips;
    private final VoiceClipSnapshots snapshots;
    private final VoiceDataExports exports;
    private final MediaDeletionService deletions;
    private final VoiceClipRewriter rewriter;
    private final ObjectStorage objectStorage;
    private final PanelActionAuditor auditor;
    private final JsonMapper jsonMapper;
    private final TrackTranscriptExport transcripts;
    private final LiveVoiceRecords liveRecords;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public VoiceDataExport export(Server server, @Nullable String actorEmail, String playerUuid, String reason) {
        String uuid = UuidUtils.normalize(playerUuid);
        VoiceDataExports.Grant grant = exports.issue(uuid, clock.instant());
        auditor.recordModerationAction(server, actorEmail, "Exported the voice data of " + uuid + ": " + reason);
        return new VoiceDataExport(uuid, grant.token(), grant.expiresAt());
    }

    public Optional<String> exportedPlayer(String token) {
        return exports.playerOf(token, clock.instant());
    }

    public void writeArchive(String playerUuid, OutputStream out) {
        List<IndexedClip> index = new ArrayList<>();
        try {
            ZipOutputStream zip = new ZipOutputStream(out);
            forEachInvolvedPage(playerUuid, clipIds -> writePage(zip, playerUuid, clipIds, index));
            LiveVoiceRecords.Exported live = liveRecords.export(playerUuid);
            if (!live.isEmpty()) {
                writeJson(zip, LIVE_FILE, live);
            }
            writeJson(zip, INDEX_FILE, new ExportIndex(playerUuid, index));
            zip.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public VoiceDataPurge purge(Server server, @Nullable String actorEmail, String playerUuid, String reason) {
        String uuid = UuidUtils.normalize(playerUuid);
        PurgeTally tally = new PurgeTally();
        LiveVoiceRecords.Purged live = LiveVoiceRecords.Purged.NOTHING;
        boolean finished = false;
        try {
            live = liveRecords.purge(uuid);
            forEachInvolvedPage(uuid, clipIds -> purgePage(server, uuid, clips.findByIds(clipIds), tally));
            finished = true;
        } finally {
            auditor.recordModerationAction(server, actorEmail, (finished ? "Purged" : "Partly purged") + " the voice data of " + uuid
                + " (" + tally.deleted + " deleted, " + tally.rewritten + " rewritten, " + tally.preserved + " kept, "
                + tally.failed + " failed, " + live.voiceLogs() + " voice log lines and " + live.watchEntries()
                + " watch entries deleted): " + reason);
        }
        return new VoiceDataPurge(tally.deleted, tally.rewritten, tally.preserved, tally.failed);
    }

    private void forEachInvolvedPage(String playerUuid, Consumer<List<String>> handler) {
        KeysetDrainer.<String, String>drain(UNTIL_EXHAUSTED, PAGE_SIZE,
            (after, limit) -> clips.findIdsInvolving(playerUuid, after, limit),
            List::getLast,
            ids -> {
                handler.accept(ids);
                return ids.size();
            });
    }

    private void purgePage(Server server, String uuid, List<VoiceClip> page, PurgeTally tally) {
        List<String> deleted = new ArrayList<>();
        Map<String, List<VoiceClipSpeaker>> speakers = clips.speakersOf(page.stream().map(VoiceClip::id).toList());
        for (VoiceClip clip : page) {
            if (clip.preserved()) {
                tally.preserved++;
            } else if (clip.targetUuid().equals(uuid)) {
                deleted.add(clip.id());
            } else if (!speaks(speakers.getOrDefault(clip.id(), List.of()), uuid)) {
                tally.count(unitOfWork.write(() -> forgetRequester(clip.id(), uuid)));
            } else {
                tally.count(rewriter.rewrite(server, clip, archive -> VoiceArchives.without(archive, uuid), Marks.forgetting(uuid)));
            }
        }
        deleteUnlessPreserved(server, deleted, tally);
    }

    private Outcome forgetRequester(String clipId, String uuid) {
        if (clips.lockById(clipId).filter(VoiceClip::preserved).isPresent()) {
            return Outcome.PRESERVED;
        }
        return clips.forgetRequester(clipId, uuid) ? Outcome.REWRITTEN : Outcome.FAILED;
    }

    private void deleteUnlessPreserved(Server server, List<String> clipIds, PurgeTally tally) {
        if (clipIds.isEmpty()) {
            return;
        }
        OwnClips own = unitOfWork.write(() -> {
            List<VoiceClip> locked = clips.lockForDeletion(clipIds);
            List<String> free = locked.stream().filter(clip -> !clip.preserved()).map(VoiceClip::id).toList();
            return new OwnClips(deletions.delete(server, MediaKind.VOICE, free), locked.size() - free.size());
        });
        tally.deleted += Math.toIntExact(own.deleted());
        tally.preserved += own.preserved();
    }

    private static boolean speaks(List<VoiceClipSpeaker> speakers, String uuid) {
        return speakers.stream().anyMatch(speaker -> speaker.speakerUuid().equals(uuid));
    }

    private void writePage(ZipOutputStream zip, String playerUuid, List<String> clipIds, List<IndexedClip> index) {
        VoiceClipSnapshots.Page<Map<Integer, ExportedTranscript>> page = snapshots.read(clipIds, transcripts::byClipAndTrack);
        page.settled().forEach(snapshot -> index.add(writeClip(zip, playerUuid, ownVoice(playerUuid, snapshot))));
        page.changing().forEach(clip -> index.add(IndexedClip.of(clip, playerUuid, List.of(), List.of(), false)));
    }

    private IndexedClip writeClip(ZipOutputStream zip, String playerUuid, OwnVoice voice) {
        VoiceClip clip = voice.snapshot().clip();
        List<VoiceClipSpeaker> own = voice.tracks();
        List<String> files = new ArrayList<>();
        boolean written = voice.archive().map(archive -> writeTracks(zip, clip, own, archive)).orElse(false);
        if (written) {
            own.forEach(speaker -> files.add(trackFile(clip, speaker)));
        }
        files.addAll(writeTranscripts(zip, clip, own, voice.snapshot().attachment()));
        return IndexedClip.of(clip, playerUuid, own, files, written || own.isEmpty());
    }

    private OwnVoice ownVoice(String playerUuid, VoiceClipSnapshot<Map<Integer, ExportedTranscript>> found) {
        VoiceClipSnapshot<Map<Integer, ExportedTranscript>> snapshot = found;
        for (int read = 1; ; read++) {
            List<VoiceClipSpeaker> tracks = snapshot.tracksOf(playerUuid);
            Optional<byte[]> archive = tracks.isEmpty() ? Optional.empty() : archiveOf(snapshot.clip());
            if (tracks.isEmpty() || archive.isPresent() || read == MAX_ARCHIVE_READS) {
                return new OwnVoice(snapshot, tracks, archive);
            }
            Optional<VoiceClipSnapshot<Map<Integer, ExportedTranscript>>> rewritten = rewrittenSince(snapshot.clip());
            if (rewritten.isEmpty()) {
                return new OwnVoice(snapshot, tracks, archive);
            }
            snapshot = rewritten.get();
        }
    }

    private Optional<VoiceClipSnapshot<Map<Integer, ExportedTranscript>>> rewrittenSince(VoiceClip clip) {
        return snapshots.read(List.of(clip.id()), transcripts::byClipAndTrack).settled().stream()
            .filter(current -> !current.clip().hasRevision(clip.revision()))
            .findFirst();
    }

    private Optional<byte[]> archiveOf(VoiceClip clip) {
        Optional<String> key = clip.completedStorageKey();
        if (key.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = objectStorage.read(key.get())) {
            return VoiceArchives.readBounded(in, clip.fileSize());
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static boolean writeTracks(ZipOutputStream zip, VoiceClip clip, List<VoiceClipSpeaker> own, byte[] archive) {
        ScannedVoiceClip scanned;
        try {
            scanned = VoiceArchives.scan(archive);
        } catch (VoiceFormatException e) {
            return false;
        }
        if (own.stream().anyMatch(speaker -> speaker.trackIndex() >= scanned.manifest().getTracksCount())) {
            return false;
        }
        try {
            for (VoiceClipSpeaker speaker : own) {
                ArchiveEntry track = scanned.track(speaker.trackIndex());
                zip.putNextEntry(new ZipEntry(trackFile(clip, speaker)));
                zip.write(archive, track.dataOffset(), track.size());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return true;
    }

    private List<String> writeTranscripts(ZipOutputStream zip, VoiceClip clip, List<VoiceClipSpeaker> own,
                                          Map<Integer, ExportedTranscript> byTrack) {
        List<String> files = new ArrayList<>();
        try {
            for (VoiceClipSpeaker speaker : own) {
                ExportedTranscript transcript = byTrack.get(speaker.trackIndex());
                if (transcript != null) {
                    String file = clip.id() + "/track-" + speaker.trackIndex() + ".transcript.json";
                    writeJson(zip, file, transcript);
                    files.add(file);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    private void writeJson(ZipOutputStream zip, String file, Object content) throws IOException {
        zip.putNextEntry(new ZipEntry(file));
        zip.write(jsonMapper.writeValueAsBytes(content));
        zip.closeEntry();
    }

    private static String trackFile(VoiceClip clip, VoiceClipSpeaker speaker) {
        return clip.id() + "/track-" + speaker.trackIndex() + ".opus";
    }

    private record OwnVoice(VoiceClipSnapshot<Map<Integer, ExportedTranscript>> snapshot, List<VoiceClipSpeaker> tracks,
                            Optional<byte[]> archive) {
    }

    private record OwnClips(long deleted, int preserved) {
    }

    private static final class PurgeTally {
        private int deleted;
        private int rewritten;
        private int preserved;
        private int failed;

        private void count(Outcome outcome) {
            switch (outcome) {
                case REWRITTEN -> rewritten++;
                case PRESERVED -> preserved++;
                case UNCHANGED, FAILED -> failed++;
            }
        }
    }

    record ExportIndex(String playerUuid, List<IndexedClip> clips) {
    }

    record IndexedClip(String clipId, String createdAt, String server, String reason, boolean preserved, boolean requested,
                       List<String> roles, List<String> files, boolean readable) {
        static IndexedClip of(VoiceClip clip, String playerUuid, List<VoiceClipSpeaker> own, List<String> files, boolean readable) {
            return new IndexedClip(clip.id(), clip.createdAt().toString(), clip.serverName(),
                clip.reason().name().toLowerCase(Locale.ROOT), clip.preserved(), requestedBy(clip, playerUuid),
                own.stream().map(speaker -> speaker.role().name().toLowerCase(Locale.ROOT)).toList(),
                files, readable);
        }

        private static boolean requestedBy(VoiceClip clip, String playerUuid) {
            return clip.requesterKind() == CaptureRequesterKind.CORE && playerUuid.equals(clip.requesterId());
        }
    }

    public record VoiceDataExport(String playerUuid, String token, Instant expiresAt) {
    }

    public record VoiceDataPurge(int deletedClips, int rewrittenClips, int preservedClips, int failedClips) {
    }
}
