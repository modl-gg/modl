package gg.modl.proto.fixtures;

import com.google.protobuf.InvalidProtocolBufferException;
import gg.modl.proto.modl.v1.RealtimeEnvelope;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

public enum NetworkEnvelopeFixtures {
    CORE_MODERATION_STATE("core-to-hub.moderation-state"),
    MEMBER_MODERATION_STATE("hub-to-member.moderation-state"),
    MEMBER_ACTION("member-to-hub.member-action"),
    CORE_MEMBER_ACTION("hub-to-core.member-action"),
    CORE_ACTION_RESULT("core-to-hub.member-action-result"),
    MEMBER_ACTION_RESULT("hub-to-member.member-action-result"),
    CORE_CAPTURE_REQUEST("core-to-hub.replay-capture-request"),
    MEMBER_CAPTURE_REQUEST("hub-to-member.replay-capture-request"),
    MEMBER_CAPTURE_RESULT("member-to-hub.replay-capture-result"),
    CORE_CAPTURE_RESULT("hub-to-core.replay-capture-result"),
    CORE_RECORD_REQUEST("core-to-hub.replay-record-request"),
    MEMBER_RECORD_REQUEST("hub-to-member.replay-record-request"),
    MEMBER_RECORDING_RESULT("member-to-hub.replay-recording-result"),
    CORE_RECORDING_RESULT("hub-to-core.replay-recording-result"),
    CORE_HOSTED_PLAYERS("core-to-hub.hosted-players"),
    MEMBER_HOSTED_PLAYERS("member-to-hub.hosted-players"),
    CORE_ROSTER("hub-to-core.network-roster"),
    CORE_STAT_WIPES("core-to-hub.stat-wipe-push"),
    MEMBER_STAT_WIPES("hub-to-member.stat-wipe-push"),
    CORE_PROXY_SERVERS("core-to-hub.proxy-servers"),
    CORE_HOSTED_PLACEMENTS("core-to-hub.hosted-placements"),
    CORE_VOICE_ROSTER("core-to-hub.voice-mute-roster"),
    MEMBER_VOICE_ROSTER("hub-to-member.voice-mute-roster"),
    CORE_VOICE_CAPTURE_REQUEST("core-to-hub.voice-capture-request"),
    MEMBER_VOICE_CAPTURE_REQUEST("hub-to-member.voice-capture-request"),
    MEMBER_VOICE_CAPTURE_RESULT("member-to-hub.voice-capture-result"),
    CORE_VOICE_CAPTURE_RESULT("hub-to-core.voice-capture-result"),
    CORE_VOICE_OFFER_QUERY("core-to-hub.voice-offer-query"),
    MEMBER_VOICE_OFFER_QUERY("hub-to-member.voice-offer-query"),
    MEMBER_VOICE_OFFER_ANSWER("member-to-hub.voice-offer-answer"),
    CORE_VOICE_OFFER_ANSWER("hub-to-core.voice-offer-answer"),
    CORE_VOICE_BUFFER_QUERY("core-to-hub.voice-buffer-query"),
    MEMBER_VOICE_BUFFER_QUERY("hub-to-member.voice-buffer-query"),
    MEMBER_VOICE_BUFFER_ANSWER("member-to-hub.voice-buffer-answer"),
    CORE_VOICE_BUFFER_ANSWER("hub-to-core.voice-buffer-answer"),
    CORE_VOICE_BUFFER_RANK("core-to-hub.voice-buffer-rank"),
    MEMBER_VOICE_BUFFER_RANK("hub-to-member.voice-buffer-rank");

    public static final String STAFF = "0f8fad5b-d9cb-469f-a165-70867728950e";
    public static final String TARGET = "1f8fad5b-d9cb-469f-a165-70867728950e";
    public static final String CORE_INSTANCE = "proxy-instance";
    public static final String MEMBER_NAME = "lobby";
    public static final String MEMBER_ADDRESS = "lobby:25565";
    public static final String VOICE_EPOCH = "0123456789abcdef";
    public static final String NETWORK_VOICE_SOURCE = "network";
    public static final String VOICE_REQUEST_ID = "voice-1";
    public static final String VOICE_CLIP_ID = "clip-1";
    public static final long VOICE_UNTIL_MS = 42_000L;

    private static final String DIRECTORY = "/network/";
    static final String EXTENSION = ".binpb";

    private final String stem;

    NetworkEnvelopeFixtures(String stem) {
        this.stem = stem;
    }

    public String fileName() {
        return stem + EXTENSION;
    }

    public byte[] bytes() {
        String resource = DIRECTORY + fileName();
        try (InputStream input = NetworkEnvelopeFixtures.class.getResourceAsStream(resource)) {
            if (input == null) throw new IllegalStateException("Missing fixture " + resource);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) bytes.write(buffer, 0, read);
            return bytes.toByteArray();
        } catch (IOException unreadable) {
            throw new UncheckedIOException("Could not read " + resource, unreadable);
        }
    }

    public RealtimeEnvelope envelope() {
        try {
            return RealtimeEnvelope.parseFrom(bytes());
        } catch (InvalidProtocolBufferException malformed) {
            throw new IllegalStateException("Malformed fixture " + fileName(), malformed);
        }
    }
}
