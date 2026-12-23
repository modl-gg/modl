package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceClipRepository;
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
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceDataService {
    public static final int MAX_CLIPS = 1000;

    private final VoiceClipRepository clips;
    private final VoiceClipStaffService staffClips;
    private final VoiceDataExports exports;
    private final MediaDeletionService deletions;
    private final HeldClipMinimizer minimizer;
    private final ObjectStorage objectStorage;
    private final PanelActionAuditor auditor;
    private final Clock clock;

    public VoiceDataExport export(Server server, @Nullable String actorEmail, String playerUuid, String reason) {
        String uuid = UuidUtils.normalize(playerUuid);
        List<VoiceClip> involved = clips.findByIds(clips.findIdsInvolving(uuid, MAX_CLIPS));
        VoiceDataExports.Grant grant = exports.issue(uuid, clock.instant());
        auditor.recordModerationAction(server, actorEmail, "Exported the voice data of " + uuid + ": " + reason);
        return new VoiceDataExport(uuid, staffClips.describeAll(involved), grant.token(), grant.expiresAt());
    }

    public Optional<String> exportedPlayer(String token) {
        return exports.playerOf(token, clock.instant());
    }

    public void writeArchive(String playerUuid, OutputStream out) {
        List<VoiceClip> involved = clips.findByIds(clips.findIdsInvolving(playerUuid, MAX_CLIPS));
        Map<String, List<VoiceClipSpeaker>> speakers = clips.speakersOf(involved.stream().map(VoiceClip::id).toList());
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (VoiceClip clip : involved) {
                List<VoiceClipSpeaker> own = speakers.getOrDefault(clip.id(), List.of()).stream()
                    .filter(speaker -> speaker.speakerUuid().equals(playerUuid))
                    .toList();
                Optional<byte[]> archive = archiveOf(clip);
                if (own.isEmpty() || archive.isEmpty()) {
                    continue;
                }
                writeTracks(zip, clip, own, archive.get());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public VoiceDataPurge purge(Server server, @Nullable String actorEmail, String playerUuid, String reason) {
        String uuid = UuidUtils.normalize(playerUuid);
        List<VoiceClip> involved = clips.findByIds(clips.findIdsInvolving(uuid, MAX_CLIPS));
        List<String> deleted = new ArrayList<>();
        int rewritten = 0;
        int preserved = 0;
        for (VoiceClip clip : involved) {
            if (clip.preserved()) {
                preserved++;
            } else if (clip.targetUuid().equals(uuid)) {
                deleted.add(clip.id());
            } else if (minimizer.minimize(server, clip)) {
                rewritten++;
            }
        }
        long removed = deleted.isEmpty() ? 0 : deletions.delete(server, MediaKind.VOICE, deleted);
        auditor.recordModerationAction(server, actorEmail, "Purged the voice data of " + uuid + ": " + reason);
        return new VoiceDataPurge(Math.toIntExact(removed), rewritten, preserved);
    }

    private Optional<byte[]> archiveOf(VoiceClip clip) {
        Optional<String> key = clip.completedStorageKey();
        if (key.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = objectStorage.read(key.get())) {
            return VoiceArchives.readBounded(in, clip.fileSize());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static void writeTracks(ZipOutputStream zip, VoiceClip clip, List<VoiceClipSpeaker> own, byte[] archive)
        throws IOException {
        ScannedVoiceClip scanned;
        try {
            scanned = VoiceArchives.scan(archive);
        } catch (VoiceFormatException e) {
            return;
        }
        for (VoiceClipSpeaker speaker : own) {
            if (speaker.trackIndex() >= scanned.manifest().getTracksCount()) {
                continue;
            }
            ArchiveEntry track = scanned.track(speaker.trackIndex());
            zip.putNextEntry(new ZipEntry(clip.id() + "/track-" + speaker.trackIndex() + ".opus"));
            zip.write(archive, track.dataOffset(), track.size());
            zip.closeEntry();
        }
    }

    public record VoiceDataExport(String playerUuid, List<VoiceClipDetails> clips, String token, Instant expiresAt) {
    }

    public record VoiceDataPurge(int deletedClips, int rewrittenClips, int preservedClips) {
    }
}
