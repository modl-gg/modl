package gg.modl.backend.media.attach;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.serverkey.ServerKeyScope;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MediaAttachRuleTest {
    private static final String TARGET = "00000000-0000-4000-8000-000000000001";
    private static final String OTHER = "00000000-0000-4000-8000-000000000002";
    private static final AttachCandidate.Summary SUMMARY = new AttachCandidate.Summary("Target", 2_000, 1, Instant.EPOCH);
    private static final MinecraftCredential MEMBER_KEY = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby");
    private static final MemberScope MEMBER = new MemberScope(MEMBER_KEY, false);

    private final Map<String, AttachCandidate> clips = Map.of(
        "pending", new AttachCandidate("pending", MediaStatus.PENDING, TARGET, captured("key-1", "request"), SUMMARY),
        "complete", new AttachCandidate("complete", MediaStatus.COMPLETE, TARGET.toUpperCase(Locale.ROOT), captured("key-1", "request"), SUMMARY),
        "failed", new AttachCandidate("failed", MediaStatus.FAILED, TARGET, captured("key-1", "request"), SUMMARY),
        "other-target", new AttachCandidate("other-target", MediaStatus.COMPLETE, OTHER, captured("key-1", "request"), SUMMARY),
        "other-key", new AttachCandidate("other-key", MediaStatus.COMPLETE, TARGET, captured("key-2", "request"), SUMMARY),
        "uncaptured", new AttachCandidate("uncaptured", MediaStatus.COMPLETE, TARGET, captured("key-1", null), SUMMARY));
    private final Map<String, AttachCandidate> replays = Map.of(
        "replay", new AttachCandidate("replay", MediaStatus.COMPLETE, TARGET, new AttachCandidate.Unrecorded(), SUMMARY));
    private final MediaAttachRule rule = new MediaAttachRule(List.of(media(MediaKind.VOICE, clips), media(MediaKind.REPLAY, replays)));

    @Test
    void aPendingOrCompleteClipOfTheReportedPlayerAttaches() {
        assertThat(rule.admits(MediaKind.VOICE, "pending", TARGET, Optional.of(MEMBER))).isTrue();
        assertThat(rule.admits(MediaKind.VOICE, "complete", TARGET, Optional.of(MEMBER))).isTrue();
    }

    @Test
    void aClipOfAnotherTargetIsNotAttached() {
        assertThat(rule.admits(MediaKind.VOICE, "other-target", TARGET, Optional.empty())).isFalse();
        assertThat(rule.admits(MediaKind.VOICE, "complete", null, Optional.empty())).isFalse();
    }

    @Test
    void aFailedOrUnknownClipIsNotAttached() {
        assertThat(rule.admits(MediaKind.VOICE, "failed", TARGET, Optional.empty())).isFalse();
        assertThat(rule.admits(MediaKind.VOICE, "missing", TARGET, Optional.empty())).isFalse();
        assertThat(rule.admits(MediaKind.REPLAY, "complete", TARGET, Optional.empty())).isFalse();
        assertThat(rule.admits(MediaKind.REPLAY, "replay", OTHER, Optional.empty())).isFalse();
    }

    @Test
    void aMemberAttachesOnlyClipsItUploadedForACaptureRequest() {
        assertThat(rule.admits(MediaKind.VOICE, "other-key", TARGET, Optional.of(MEMBER))).isFalse();
        assertThat(rule.admits(MediaKind.VOICE, "uncaptured", TARGET, Optional.of(MEMBER))).isFalse();
        assertThat(rule.admits(MediaKind.VOICE, "other-key", TARGET, Optional.empty())).isTrue();
    }

    @Test
    void aMemberAttachesAReplayWithoutProvenanceOnlyToATicketItFiled() {
        assertThat(rule.admits(MediaKind.REPLAY, "replay", TARGET, Optional.empty())).isTrue();
        assertThat(rule.admits(MediaKind.REPLAY, "replay", TARGET, Optional.of(MemberScope.filing(MEMBER_KEY)))).isTrue();
        assertThat(rule.admits(MediaKind.REPLAY, "replay", TARGET, Optional.of(MEMBER))).isFalse();
    }

    private static AttachableMedia media(MediaKind kind, Map<String, AttachCandidate> candidates) {
        return new AttachableMedia() {
            @Override
            public MediaKind kind() {
                return kind;
            }

            @Override
            public Optional<AttachCandidate> find(String mediaId) {
                return Optional.ofNullable(candidates.get(mediaId));
            }

            @Override
            public List<AttachCandidate> findAll(Collection<String> mediaIds) {
                return mediaIds.stream().map(candidates::get).filter(Objects::nonNull).toList();
            }
        };
    }

    private static AttachCandidate.Captured captured(String keyId, String requestId) {
        return new AttachCandidate.Captured(keyId, requestId);
    }
}
