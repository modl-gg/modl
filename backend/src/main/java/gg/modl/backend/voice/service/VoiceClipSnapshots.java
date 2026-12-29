package gg.modl.backend.voice.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoiceClipSnapshots {
    static final int MAX_READS = 5;

    private final VoiceClipRepository clips;
    private final UnitOfWork unitOfWork;

    public <T> Page<T> read(Collection<String> clipIds, Attachments<T> attachments) {
        return unitOfWork.read(() -> settle(clips.findByIds(clipIds), attachments));
    }

    public <T> List<VoiceClipSnapshot<T>> require(Collection<String> clipIds, Attachments<T> attachments) {
        Page<T> page = read(clipIds, attachments);
        if (!page.changing().isEmpty()) {
            throw VoiceFailures.clipChanged();
        }
        return page.settled();
    }

    public <T> Optional<VoiceClipSnapshot<T>> find(String clipId, Attachments<T> attachments) {
        return require(List.of(clipId), attachments).stream().findFirst();
    }

    private <T> Page<T> settle(List<VoiceClip> found, Attachments<T> attachments) {
        List<VoiceClipSnapshot<T>> settled = new ArrayList<>(found.size());
        List<VoiceClip> open = found;
        for (int read = 0; read < MAX_READS && !open.isEmpty(); read++) {
            List<String> ids = open.stream().map(VoiceClip::id).toList();
            Map<String, List<VoiceClipSpeaker>> speakers = clips.speakersOf(ids);
            Map<String, T> attached = attachments.load(ids);
            Map<String, VoiceClip> current = clips.findByIds(ids).stream().collect(Collectors.toMap(VoiceClip::id, Function.identity()));
            List<VoiceClip> changed = new ArrayList<>();
            for (VoiceClip before : open) {
                VoiceClip after = current.get(before.id());
                if (after == null) {
                    continue;
                }
                if (after.hasRevision(before.revision())) {
                    settled.add(new VoiceClipSnapshot<>(after, speakers.getOrDefault(after.id(), List.of()),
                        Objects.requireNonNull(attached.get(after.id()), "Every requested voice clip needs an attachment")));
                } else {
                    changed.add(after);
                }
            }
            open = changed;
        }
        return new Page<>(settled, open);
    }

    @FunctionalInterface
    public interface Attachments<T> {
        Map<String, T> load(List<String> clipIds);
    }

    public record Page<T>(List<VoiceClipSnapshot<T>> settled, List<VoiceClip> changing) {
        public Page {
            settled = List.copyOf(settled);
            changing = List.copyOf(changing);
        }
    }
}
