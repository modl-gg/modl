package gg.modl.backend.voice.service;

import gg.modl.backend.storage.UploadTarget;

public record VoiceClipUploadTarget(String clipId, UploadTarget target) {
}
