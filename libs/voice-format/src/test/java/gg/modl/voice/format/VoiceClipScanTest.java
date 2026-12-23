package gg.modl.voice.format;

import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class VoiceClipScanTest {
    private static final String SECOND_REPORTER = "00000000-0000-4000-8000-000000000003";
    private static final String LETTERED_TARGET = "abcdef00-0000-4000-8000-0000000000fe";
    private static final byte EMPTY_AUDIENCE_TAG = 0x52;

    private interface Crafted {
        byte[] bytes() throws IOException;
    }

    @Test
    void anArchiveFromTheWriterPassesTheScan() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        byte[] archive = clip.archive();

        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);

        assertEquals(clip.manifest, scanned.manifest());
        assertEquals(2, scanned.tracks().size());
        assertEquals(2_000, scanned.tracks().get(0).durationMs());
        assertEquals(archive.length, scanned.sizeBytes());
        for (int i = 0; i < clip.tracks.size(); i++) {
            ArchiveEntry entry = scanned.track(i);
            byte[] stored = new byte[entry.size()];
            System.arraycopy(archive, entry.dataOffset(), stored, 0, entry.size());
            assertArrayEquals(clip.tracks.get(i), stored);
        }
    }

    @Test
    void everyRefusalOfTheFixtureHasACraftedArchiveThatTheScanRefusesWithIt() throws IOException {
        Map<VoiceRefusal, Crafted> crafted = craftedArchives();
        Set<VoiceRefusal> missing = EnumSet.allOf(VoiceRefusal.class);
        missing.removeAll(crafted.keySet());
        assertEquals(EnumSet.noneOf(VoiceRefusal.class), missing, "every refusal needs a crafted archive");
        for (Map.Entry<VoiceRefusal, Crafted> entry : crafted.entrySet()) {
            byte[] bytes = entry.getValue().bytes();
            try {
                VoiceClipScan.scan(bytes);
                fail("the scan accepted the archive crafted for " + entry.getKey());
            } catch (VoiceFormatException refused) {
                assertEquals(entry.getKey(), refused.refusal(), refused.getMessage());
            }
        }
    }

    @Test
    void aSegmentIsScannedAsOneTrackWithinTheSegmentLimit() throws IOException {
        byte[] track = TestClips.track(1_000, 0, TestClips.sine(50, 440, 1), 1);
        assertEquals(1_000, VoiceClipScan.scanSegment(track, 0, track.length, VoiceLimits.MAX_SVC_PACKET_BYTES).durationMs());

        byte[] oversized = new byte[VoiceLimits.MAX_SEGMENT_BYTES + 1];
        VoiceFormatException refused = assertThrows(VoiceFormatException.class,
                () -> VoiceClipScan.scanSegment(oversized, 0, oversized.length, VoiceLimits.MAX_SVC_PACKET_BYTES));
        assertEquals(VoiceRefusal.ARCHIVE_TOO_LARGE, refused.refusal());
    }

    @Test
    void plasmoVoiceClipsMayCarryLargerPackets() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        byte[] large = largePacketTrack();
        VoiceClipManifest plasmo = clip.manifest.toBuilder()
                .setVoicePlugin(VoicePlugin.newBuilder().setKind(VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE).setVersion("2.1.17"))
                .build();

        VoiceClipScan.scan(clip.withManifest(plasmo).withTrack(1, large).archive());
        VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(clip.withTrack(1, large).archive()));
        assertEquals(VoiceRefusal.OPUS_PACKET_TOO_LARGE, refused.refusal());
    }

    private static Map<VoiceRefusal, Crafted> craftedArchives() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        byte[] valid = clip.archive();
        byte[] manifest = clip.manifest.toByteArray();
        byte[] track0 = clip.tracks.get(0);
        byte[] track1 = clip.tracks.get(1);
        Map<VoiceRefusal, Crafted> crafted = new EnumMap<>(VoiceRefusal.class);
        crafted.put(VoiceRefusal.ARCHIVE_TOO_LARGE, () -> new byte[(int) VoiceLimits.MAX_COMPRESSED_BYTES + 1]);
        crafted.put(VoiceRefusal.ARCHIVE_TRUNCATED, () -> copyOf(valid, centralStart(valid) - 10));
        crafted.put(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH, () -> {
            byte[] bytes = valid.clone();
            int central = centralStart(bytes);
            bytes[central + StoredZip.CENTRAL_HEADER_BYTES] = 'C';
            return bytes;
        });
        crafted.put(VoiceRefusal.COMPRESSED_ENTRY, () -> {
            RawZip zip = standard(manifest, track0, track1);
            return zip.bytes();
        });
        crafted.put(VoiceRefusal.DATA_DESCRIPTOR_PRESENT, () -> entryChanged(manifest, track0, track1, entry -> entry.flags = StoredZip.DATA_DESCRIPTOR_FLAG));
        crafted.put(VoiceRefusal.DUPLICATE_ENTRY, () -> new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest)
                .add(VoiceClipFormat.trackEntry(0), track0).add(VoiceClipFormat.trackEntry(0), track1).bytes());
        crafted.put(VoiceRefusal.DURATION_MISMATCH, () -> clip.withManifest(clip.manifest.toBuilder().setDurationMs(2_500).build()).archive());
        crafted.put(VoiceRefusal.DURATION_TOO_LONG, () -> clip.withManifest(clip.manifest.toBuilder().setDurationMs(VoiceLimits.MAX_DURATION_MS + 1).build()).archive());
        crafted.put(VoiceRefusal.ENTRY_CHECKSUM_MISMATCH, () -> {
            byte[] bytes = valid.clone();
            bytes[StoredZip.LOCAL_HEADER_BYTES + VoiceClipFormat.MANIFEST_ENTRY.length() + 1] ^= 0x01;
            return bytes;
        });
        crafted.put(VoiceRefusal.ENTRY_NAME_OUTSIDE_SCHEME, () -> new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest)
                .add("../tracks/0.opus", track0).bytes());
        crafted.put(VoiceRefusal.EXTRA_FIELD_PRESENT, () -> entryChanged(manifest, track0, track1, entry -> entry.extra = new byte[] {0x55, 0x54, 0, 0}));
        crafted.put(VoiceRefusal.GAP_BETWEEN_ENTRIES, () -> {
            int central = centralStart(valid);
            byte[] bytes = new byte[valid.length + 4];
            System.arraycopy(valid, 0, bytes, 0, central);
            System.arraycopy(valid, central, bytes, central + 4, valid.length - central);
            return bytes;
        });
        crafted.put(VoiceRefusal.GRANULE_OUT_OF_ORDER, () -> {
            byte[] changed = track0.clone();
            int page = RawOgg.pageStart(changed, 2);
            LittleEndian.putS64(changed, page + 6, LittleEndian.s64(changed, page + 6) + 960);
            RawOgg.rechecksum(changed, page);
            return clip.withTrack(0, changed).archive();
        });
        crafted.put(VoiceRefusal.INVALID_MANIFEST, () -> new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, new byte[] {(byte) 0xFF, (byte) 0xFF})
                .add(VoiceClipFormat.trackEntry(0), track0).add(VoiceClipFormat.trackEntry(1), track1).bytes());
        crafted.put(VoiceRefusal.INVALID_OGG_STREAM, () -> clip.withTrack(1, "not an ogg stream".getBytes(StandardCharsets.US_ASCII)).archive());
        crafted.put(VoiceRefusal.INVALID_OPUS_HEAD, () -> {
            byte[] changed = track0.clone();
            changed[OggOpusStream.HEADER_BYTES + 1 + 8] = 2;
            RawOgg.rechecksum(changed, 0);
            return clip.withTrack(0, changed).archive();
        });
        crafted.put(VoiceRefusal.INVALID_OPUS_PACKET, () -> clip.withTrack(1, RawOgg.withHeaders(1)
                .page(OggOpusStream.FLAG_LAST, 0, new byte[] {(byte) 0xFB, 0}).bytes()).archive());
        crafted.put(VoiceRefusal.INVALID_OPUS_TAGS, () -> {
            byte[] changed = track0.clone();
            int page = RawOgg.pageStart(changed, 1);
            changed[page + OggOpusStream.HEADER_BYTES + 1 + 12] = 'M';
            RawOgg.rechecksum(changed, page);
            return clip.withTrack(0, changed).archive();
        });
        crafted.put(VoiceRefusal.INVALID_PAGE_CHECKSUM, () -> {
            byte[] changed = track1.clone();
            changed[RawOgg.pageStart(changed, 2) + 22] ^= 0x01;
            return clip.withTrack(1, changed).archive();
        });
        crafted.put(VoiceRefusal.INVALID_REPORTER_TRACKS, () -> clip.withManifest(clip.manifest.toBuilder()
                .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF).build()).archive());
        crafted.put(VoiceRefusal.INVALID_SPEAKER_NAME, () -> clip.withManifest(clip.manifest.toBuilder()
                .setTracks(1, clip.manifest.getTracks(1).toBuilder().setSpeakerName("not a name!")).build()).archive());
        crafted.put(VoiceRefusal.LEADING_BYTES, () -> {
            byte[] bytes = new byte[valid.length + 1];
            System.arraycopy(valid, 0, bytes, 1, valid.length);
            return bytes;
        });
        crafted.put(VoiceRefusal.MANIFEST_NOT_FIRST, () -> new RawZip().add(VoiceClipFormat.trackEntry(0), track0)
                .add(VoiceClipFormat.MANIFEST_ENTRY, manifest).bytes());
        crafted.put(VoiceRefusal.MANIFEST_TOO_LARGE, () -> new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, withEmptyAudienceSamples(manifest))
                .add(VoiceClipFormat.trackEntry(0), track0).add(VoiceClipFormat.trackEntry(1), track1).bytes());
        crafted.put(VoiceRefusal.MISSING_TRACK, () -> new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest)
                .add(VoiceClipFormat.trackEntry(1), track1).bytes());
        crafted.put(VoiceRefusal.OPUS_PACKET_TOO_LARGE, () -> clip.withTrack(1, largePacketTrack()).archive());
        crafted.put(VoiceRefusal.TOO_MANY_AUDIENCE_SAMPLES, () -> {
            VoiceClipManifest.Builder builder = clip.manifest.toBuilder();
            for (int i = 0; i <= VoiceLimits.MAX_AUDIENCE_SAMPLES; i++) builder.addAudience(VoiceAudience.newBuilder().setAtMs(i).setListenerTracks(2));
            return clip.withManifest(builder.build()).archive();
        });
        crafted.put(VoiceRefusal.TOO_MANY_MUTED_ATTEMPTS, () -> {
            VoiceClipManifest.Builder builder = clip.manifest.toBuilder();
            for (int i = 0; i <= VoiceLimits.MAX_MUTED_ATTEMPTS; i++) builder.addMutedAttempts(MutedAttempt.newBuilder().setStartMs(i).setDurationMs(1));
            return clip.withManifest(builder.build()).archive();
        });
        crafted.put(VoiceRefusal.TOO_MANY_SPANS, () -> {
            VoiceTrack.Builder track = clip.manifest.getTracks(0).toBuilder().clearSpans();
            for (int i = 0; i <= VoiceLimits.MAX_SPANS_PER_TRACK; i++) track.addSpans(VoiceSpan.newBuilder().setStartMs(i / 2).setEndMs(i / 2));
            return clip.withManifest(clip.manifest.toBuilder().setTracks(0, track).build()).archive();
        });
        crafted.put(VoiceRefusal.TOO_MANY_TRACKS, () -> {
            VoiceClipManifest.Builder builder = clip.manifest.toBuilder();
            for (int i = 2; i <= VoiceLimits.MAX_TRACKS; i++) {
                builder.addTracks(TestClips.trackEntry(i, TestClips.OTHER, "Other", VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT));
            }
            return new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, builder.build().toByteArray())
                    .add(VoiceClipFormat.trackEntry(0), track0).add(VoiceClipFormat.trackEntry(1), track1).bytes();
        });
        crafted.put(VoiceRefusal.TRACK_COUNT_MISMATCH, () -> new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest)
                .add(VoiceClipFormat.trackEntry(0), track0).bytes());
        crafted.put(VoiceRefusal.TRAILING_BYTES, () -> copyOf(valid, valid.length + 1));
        crafted.put(VoiceRefusal.UNSUPPORTED_CHANNEL_COUNT, () -> clip.withManifest(clip.manifest.toBuilder()
                .setTracks(1, clip.manifest.getTracks(1).toBuilder().setChannels(3)).build()).archive());
        crafted.put(VoiceRefusal.UNSUPPORTED_ENTRY_FLAGS, () -> entryChanged(manifest, track0, track1, entry -> entry.flags = 0x0800));
        crafted.put(VoiceRefusal.UNSUPPORTED_SAMPLE_RATE, () -> clip.withManifest(clip.manifest.toBuilder().setSampleRate(44_100).build()).archive());
        crafted.put(VoiceRefusal.ZIP_COMMENT_PRESENT, () -> standardStored(manifest, track0, track1).comment("hidden").bytes());
        crafted.put(VoiceRefusal.ZIP64_NOT_SUPPORTED, () -> entryChanged(manifest, track0, track1, entry -> entry.versionNeeded = StoredZip.ZIP64_VERSION));
        return crafted;
    }

    @Test
    void theLargestValidManifestFitsTheManifestLimit() throws VoiceFormatException {
        VoiceClipManifest largest = largestValidManifest();

        ManifestCheck.check(largest);
        assertTrue(largest.getSerializedSize() <= VoiceLimits.MAX_MANIFEST_BYTES, largest.getSerializedSize() + " bytes");
    }

    @Test
    void everyBoundedUnsignedFieldIsRefusedAtTheTopOfItsRange() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        VoiceClipManifest base = clip.manifest;
        int max = 0xFFFFFFFF;
        Map<String, VoiceClipManifest> crafted = new LinkedHashMap<>();
        crafted.put("duration", base.toBuilder().setDurationMs(max).build());
        crafted.put("track index", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder().setIndex(max)).build());
        crafted.put("channels", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder().setChannels(max)).build());
        crafted.put("speech", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder().setSpeechMs(max)).build());
        crafted.put("first packet", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder().setFirstPacketMs(max).setLastPacketMs(max)).build());
        crafted.put("last packet", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder().setLastPacketMs(max)).build());
        crafted.put("span start", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder()
                .setSpans(0, VoiceSpan.newBuilder().setStartMs(max).setEndMs(max))).build());
        crafted.put("span end", base.toBuilder().setTracks(1, base.getTracks(1).toBuilder()
                .setSpans(0, VoiceSpan.newBuilder().setStartMs(1_000).setEndMs(max))).build());
        crafted.put("audience speaker", base.toBuilder().addAudience(VoiceAudience.newBuilder().setSpeakerIndex(max).setListenerTracks(2)).build());
        crafted.put("audience time", base.toBuilder().addAudience(VoiceAudience.newBuilder().setAtMs(max).setListenerTracks(2)).build());
        crafted.put("audience listeners", base.toBuilder().addAudience(VoiceAudience.newBuilder().setListenerTracks(max)).build());
        crafted.put("audience outside", base.toBuilder().addAudience(VoiceAudience.newBuilder().setListenerTracks(2).setOutsideListeners(max)).build());
        crafted.put("attempt speaker", base.toBuilder().addMutedAttempts(MutedAttempt.newBuilder().setSpeakerIndex(max).setDurationMs(1)).build());
        crafted.put("attempt start", base.toBuilder().addMutedAttempts(MutedAttempt.newBuilder().setStartMs(max).setDurationMs(1)).build());
        crafted.put("attempt duration", base.toBuilder().addMutedAttempts(MutedAttempt.newBuilder().setStartMs(1).setDurationMs(max)).build());
        for (Map.Entry<String, VoiceClipManifest> entry : crafted.entrySet()) {
            byte[] archive = clip.withManifest(entry.getValue()).archive();
            assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(archive), entry.getKey());
        }
    }

    @Test
    void zipConfusionWithTwoEntriesUnderOneNameInTheCentralDirectoryIsRefused() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        byte[] bytes = clip.archive();
        int central = centralStart(bytes);
        int second = central + StoredZip.CENTRAL_HEADER_BYTES + VoiceClipFormat.MANIFEST_ENTRY.length();
        LittleEndian.putU32(bytes, second + 42, 0);

        VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(bytes));
        assertEquals(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH, refused.refusal());
    }

    @Test
    void aSecondEndRecordHiddenAfterTheFirstIsRefused() throws IOException {
        byte[] valid = TestClips.valid().archive();
        byte[] doubled = new byte[valid.length + StoredZip.END_BYTES];
        System.arraycopy(valid, 0, doubled, 0, valid.length);
        System.arraycopy(valid, valid.length - StoredZip.END_BYTES, doubled, valid.length, StoredZip.END_BYTES);

        VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(doubled));
        assertEquals(VoiceRefusal.TRAILING_BYTES, refused.refusal());
    }

    @Test
    void aTargetTrackThatIsNotFirstIsRefused() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        VoiceClipManifest swapped = clip.manifest.toBuilder()
                .setTracks(0, clip.manifest.getTracks(1).toBuilder().setIndex(0))
                .setTracks(1, clip.manifest.getTracks(0).toBuilder().setIndex(1))
                .build();

        VoiceFormatException refused = assertThrows(VoiceFormatException.class,
                () -> VoiceClipScan.scan(clip.withManifest(swapped).withTrack(0, clip.tracks.get(1)).withTrack(1, clip.tracks.get(0)).archive()));
        assertEquals(VoiceRefusal.INVALID_MANIFEST, refused.refusal());
    }

    @Test
    void reporterTracksOfASecondSpeakerAreRefused() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        VoiceClipManifest twoReporters = clip.manifest.toBuilder()
                .addTracks(clip.manifest.getTracks(1).toBuilder().setIndex(2).setSpeakerUuid(SECOND_REPORTER))
                .build();
        TestClips.Clip smuggled = new TestClips.Clip(twoReporters, List.of(clip.tracks.get(0), clip.tracks.get(1), clip.tracks.get(1)));

        VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(smuggled.archive()));
        assertEquals(VoiceRefusal.INVALID_REPORTER_TRACKS, refused.refusal());
    }

    @Test
    void aReporterWhoAlsoHasAContextTrackIsRefused() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        VoiceClipManifest doubled = clip.manifest.toBuilder()
                .addTracks(clip.manifest.getTracks(1).toBuilder().setIndex(2).setRole(VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT))
                .build();
        TestClips.Clip smuggled = new TestClips.Clip(doubled, List.of(clip.tracks.get(0), clip.tracks.get(1), clip.tracks.get(1)));

        VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(smuggled.archive()));
        assertEquals(VoiceRefusal.INVALID_REPORTER_TRACKS, refused.refusal());
    }

    @Test
    void oneReporterWithAMonoAndAStereoTrackPassesTheScan() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        byte[] stereo = TestClips.track(2_000, 1_000, TestClips.sine(20, 660, 2), 2);
        VoiceClipManifest twoTracks = clip.manifest.toBuilder()
                .addTracks(clip.manifest.getTracks(1).toBuilder().setIndex(2).setChannels(2))
                .build();

        VoiceClipScan.scan(new TestClips.Clip(twoTracks, List.of(clip.tracks.get(0), clip.tracks.get(1), stereo)).archive());
    }

    @Test
    void aLowerCaseTargetUuidWithHexLettersPassesTheScan() throws IOException {
        TestClips.Clip clip = TestClips.valid();

        VoiceClipScan.scan(withTarget(clip, LETTERED_TARGET, LETTERED_TARGET).archive());
    }

    @Test
    void anUpperCaseTargetUuidIsRefused() throws IOException {
        TestClips.Clip clip = TestClips.valid();
        String upper = LETTERED_TARGET.toUpperCase(Locale.ROOT);

        VoiceFormatException refused = assertThrows(VoiceFormatException.class, () -> VoiceClipScan.scan(withTarget(clip, upper, upper).archive()));
        assertEquals(VoiceRefusal.INVALID_MANIFEST, refused.refusal());
    }

    @Test
    void aTargetTrackWhoseUuidDiffersOnlyInCaseIsRefused() throws IOException {
        TestClips.Clip clip = TestClips.valid();

        VoiceFormatException refused = assertThrows(VoiceFormatException.class,
                () -> VoiceClipScan.scan(withTarget(clip, LETTERED_TARGET, LETTERED_TARGET.toUpperCase(Locale.ROOT)).archive()));
        assertEquals(VoiceRefusal.INVALID_MANIFEST, refused.refusal());
    }

    private static byte[] withEmptyAudienceSamples(byte[] manifest) {
        int samples = (VoiceLimits.MAX_MANIFEST_BYTES - manifest.length) / 2 + 1;
        byte[] padded = new byte[manifest.length + 2 * samples];
        System.arraycopy(manifest, 0, padded, 0, manifest.length);
        for (int i = manifest.length; i < padded.length; i += 2) padded[i] = EMPTY_AUDIENCE_TAG;
        return padded;
    }

    private static VoiceClipManifest largestValidManifest() {
        int duration = VoiceLimits.MAX_DURATION_MS;
        String wide = "\u20ac";
        VoiceClipManifest.Builder manifest = TestClips.manifest(duration)
                .setClipStartedAtMs(Long.MAX_VALUE)
                .setServerName(wide.repeat(64))
                .setMcVersion(wide.repeat(32))
                .setVoicePlugin(VoicePlugin.newBuilder().setKind(VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE).setVersion(wide.repeat(32)));
        for (int index = 0; index < VoiceLimits.MAX_TRACKS; index++) {
            String uuid = index == 0 ? TestClips.TARGET : String.format(Locale.ROOT, "00000000-0000-4000-8000-%012x", 0xabcdef000000L + index);
            VoiceTrackRole role = index == 0 ? VoiceTrackRole.VOICE_TRACK_ROLE_TARGET : VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT;
            VoiceTrack.Builder track = TestClips.trackEntry(index, uuid, "Speaker_Name_16c", role)
                    .setPacketCount(-1).setSpeechMs(duration).setFirstPacketMs(duration).setLastPacketMs(duration).setChannels(2);
            for (int span = 0; span < VoiceLimits.MAX_SPANS_PER_TRACK; span++) {
                track.addSpans(VoiceSpan.newBuilder().setStartMs(duration).setEndMs(duration).setWhisper(true).setGroupIdHash(-1L));
            }
            manifest.addTracks(track);
        }
        for (int i = 0; i < VoiceLimits.MAX_AUDIENCE_SAMPLES; i++) {
            manifest.addAudience(VoiceAudience.newBuilder().setAtMs(duration).setSpeakerIndex(VoiceLimits.MAX_TRACKS - 1)
                    .setListenerTracks(0xFFFF).setOutsideListeners(VoiceLimits.MAX_LISTENERS_PER_SAMPLE));
        }
        for (int i = 0; i < VoiceLimits.MAX_MUTED_ATTEMPTS; i++) {
            manifest.addMutedAttempts(MutedAttempt.newBuilder().setSpeakerIndex(VoiceLimits.MAX_TRACKS - 1)
                    .setStartMs(duration / 2).setDurationMs(duration / 2));
        }
        return manifest.build();
    }

    private static TestClips.Clip withTarget(TestClips.Clip clip, String targetUuid, String trackUuid) {
        return clip.withManifest(clip.manifest.toBuilder()
                .setTargetUuid(targetUuid)
                .setTracks(0, clip.manifest.getTracks(0).toBuilder().setSpeakerUuid(trackUuid))
                .build());
    }

    private static byte[] largePacketTrack() throws IOException {
        byte[] packet = new byte[1_301];
        packet[0] = (byte) 0x79;
        byte[][] silence = new byte[16][];
        for (int i = 0; i < silence.length; i++) silence[i] = OpusSilence.packet(1, OpusSilence.MAX_FRAMES_PER_PACKET);
        long silentSamples = 16L * OpusSilence.MAX_FRAMES_PER_PACKET * OpusSilence.FRAME_SAMPLES;
        return RawOgg.withHeaders(1)
                .page(0, silentSamples, silence)
                .page(OggOpusStream.FLAG_LAST, silentSamples + 1_920, packet)
                .bytes();
    }

    private static RawZip standard(byte[] manifest, byte[] track0, byte[] track1) {
        RawZip zip = new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest);
        zip.last().method = 8;
        return zip.add(VoiceClipFormat.trackEntry(0), track0).add(VoiceClipFormat.trackEntry(1), track1);
    }

    private static RawZip standardStored(byte[] manifest, byte[] track0, byte[] track1) {
        return new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest)
                .add(VoiceClipFormat.trackEntry(0), track0).add(VoiceClipFormat.trackEntry(1), track1);
    }

    private interface EntryChange {
        void apply(RawZip.Entry entry);
    }

    private static byte[] entryChanged(byte[] manifest, byte[] track0, byte[] track1, EntryChange change) {
        RawZip zip = new RawZip().add(VoiceClipFormat.MANIFEST_ENTRY, manifest).add(VoiceClipFormat.trackEntry(0), track0);
        change.apply(zip.last());
        return zip.add(VoiceClipFormat.trackEntry(1), track1).bytes();
    }

    private static int centralStart(byte[] archive) {
        return (int) LittleEndian.u32(archive, archive.length - StoredZip.END_BYTES + 16);
    }

    private static byte[] copyOf(byte[] data, int length) {
        byte[] copy = new byte[length];
        System.arraycopy(data, 0, copy, 0, Math.min(length, data.length));
        return copy;
    }
}
