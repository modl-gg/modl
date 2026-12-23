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
    private static final MinecraftCredential MEMBER = new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby");

    private final Map<String, AttachCandidate> clips = Map.of(
        "pending", new AttachCandidate("pending", MediaStatus.PENDING, TARGET, captured("key-1", "request"), SUMMARY),
        "complete", new AttachCandidate("complete", MediaStatus.COMPLETE, TARGET.toUpperCase(Locale.ROOT), captured("key-1", "request"), SUMMARY),
        "failed", new AttachCandidate("failed", MediaStatus.FAILED, TARGET, captured("key-1", "request"), SUMMARY),
        "other-target", new AttachCandidate("other-target", MediaStatus.COMPLETE, OTHER, captured("key-1", "request"), SUMMARY),
        "other-key", new AttachCandidate("other-key", MediaStatus.COMPLETE, TARGET, captured("key-2", "request"), SUMMARY),
        "uncaptured", new AttachCandidate("uncaptured", MediaStatus.COMPLETE, TARGET, captured("key-1", null), SUMMARY));
    private final MediaAttachRule rule = new MediaAttachRule(List.of(new AttachableMedia() {
        @Override
        public MediaKind kind() {
            return MediaKind.VOICE;
        }

        @Override
        public Optional<AttachCandidate> find(String mediaId) {
            return Optional.ofNullable(clips.get(mediaId));
        }

        @Override
        public List<AttachCandidate> findAll(Collection<String> mediaIds) {
            return mediaIds.stream().map(clips::get).filter(Objects::nonNull).toList();
        }
    }));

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
    }

    @Test
    void aMemberAttachesOnlyClipsItUploadedForACaptureRequest() {
        assertThat(rule.admits(MediaKind.VOICE, "other-key", TARGET, Optional.of(MEMBER))).isFalse();
        assertThat(rule.admits(MediaKind.VOICE, "uncaptured", TARGET, Optional.of(MEMBER))).isFalse();
        assertThat(rule.admits(MediaKind.VOICE, "other-key", TARGET, Optional.empty())).isTrue();
    }

    private static AttachCandidate.Captured captured(String keyId, String requestId) {
        return new AttachCandidate.Captured(keyId, requestId);
    }
}
