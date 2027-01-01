package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ChatMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

final class VoiceMuteRosterCache {
    static final long PERMANENT = Long.MAX_VALUE;
    private static final MuteRoster NOBODY_MUTED = new MuteRoster(Map.of(), Map.of(), new TreeSet<>());

    private final Clock clock;
    private final RetiringSources<Source> sources;

    VoiceMuteRosterCache(Clock clock) {
        this.clock = clock;
        this.sources = new RetiringSources<>(clock);
    }

    synchronized boolean accept(String coreConnectionId, CoreIdentity core, String sourceInstanceId, VoiceMuteRosterEvent page) {
        return sources.claim(sourceInstanceId, core, coreConnectionId, Source::new).accept(page);
    }

    synchronized boolean hasRoster(String sourceInstanceId) {
        return sources.find(sourceInstanceId).filter(source -> source.epoch != null).isPresent();
    }

    synchronized MuteRoster merged(Predicate<String> hostedByAnOpenCore) {
        MuteRoster merged = new MuteRoster(new HashMap<>(), new TreeMap<>(), new TreeSet<>());
        for (Source source : sources.open()) {
            merge(source.applied, player -> true, merged);
        }
        for (Source source : sources.closed()) {
            merge(source.applied, hostedByAnOpenCore.negate(), merged);
        }
        return merged;
    }

    private void merge(MuteRoster roster, Predicate<String> speaksFor, MuteRoster merged) {
        long now = clock.millis();
        roster.voice().forEach((player, until) -> {
            if (until > now && speaksFor.test(player)) {
                merged.voice().merge(player, until, Math::max);
            }
        });
        roster.chat().forEach((player, mute) -> {
            if (until(mute) > now && speaksFor.test(player)) {
                merged.chat().merge(player, mute, VoiceMuteRosterCache::longer);
            }
        });
        merged.mutedCommands().addAll(roster.mutedCommands());
    }

    private static ChatMuteEntry longer(ChatMuteEntry first, ChatMuteEntry second) {
        return until(second) > until(first) ? second : first;
    }

    private static long until(ChatMuteEntry mute) {
        return mute.hasUntilMs() ? mute.getUntilMs() : PERMANENT;
    }

    synchronized void coreClosed(String coreConnectionId) {
        sources.closed(coreConnectionId);
    }

    synchronized boolean coreJoined(String sourceInstanceId, CoreIdentity core, String coreConnectionId) {
        return muteAnyone(sources.joined(sourceInstanceId, core, coreConnectionId));
    }

    synchronized boolean retireDue() {
        return muteAnyone(sources.due());
    }

    private static boolean muteAnyone(List<Source> removed) {
        return removed.stream().anyMatch(source -> !source.applied.isEmpty());
    }

    private static final class Source {
        private final PageCollector<VoiceMuteRosterEvent> pages = new PageCollector<>();
        private @Nullable String epoch;
        private long revision;
        private MuteRoster applied = NOBODY_MUTED;

        private boolean accept(VoiceMuteRosterEvent page) {
            if (page.getEpoch().equals(epoch) && Long.compareUnsigned(page.getRevision(), revision) <= 0) {
                return false;
            }
            return pages.accept(page.getEpoch(), page.getRevision(), page.getPage(), page.getPageCount(), page)
                .map(this::apply)
                .orElse(false);
        }

        private boolean apply(List<VoiceMuteRosterEvent> round) {
            VoiceMuteRosterEvent first = round.get(0);
            epoch = first.getEpoch();
            revision = first.getRevision();
            MuteRoster before = applied;
            applied = rosterOf(round);
            return !applied.equals(before);
        }

        private static MuteRoster rosterOf(List<VoiceMuteRosterEvent> round) {
            Map<String, Long> voice = new HashMap<>();
            Map<String, ChatMuteEntry> chat = new HashMap<>();
            TreeSet<String> mutedCommands = new TreeSet<>();
            for (VoiceMuteRosterEvent page : round) {
                for (VoiceMuteEntry entry : page.getEntriesList()) {
                    voice.put(entry.getMinecraftUuid().toLowerCase(Locale.ROOT), entry.hasUntilMs() ? entry.getUntilMs() : PERMANENT);
                }
                for (ChatMuteEntry entry : page.getChatEntriesList()) {
                    chat.put(entry.getMinecraftUuid().toLowerCase(Locale.ROOT), entry);
                }
                mutedCommands.addAll(page.getMutedCommandsList());
            }
            return new MuteRoster(voice, chat, mutedCommands);
        }
    }
}
