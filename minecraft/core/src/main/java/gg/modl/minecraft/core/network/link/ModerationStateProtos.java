package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.util.Uuids;
import gg.modl.minecraft.core.network.Freeze;
import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationState;
import gg.modl.minecraft.core.network.StaffSessionState;
import gg.modl.proto.modl.v1.FrozenPlayer;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.StaffSession;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class ModerationStateProtos {
    private ModerationStateProtos() {
    }

    static List<ModerationStateEvent> pages(ModerationSnapshot snapshot) {
        List<FrozenPlayer> frozen = frozen(snapshot.getState());
        List<StaffSession> staff = staff(snapshot.getState());
        int pageCount = Math.max(1, Math.max(pagesFor(frozen), pagesFor(staff)));
        List<ModerationStateEvent> pages = new ArrayList<>(pageCount);
        for (int page = 0; page < pageCount; page++) {
            ModerationStateEvent.Builder event = ModerationStateEvent.newBuilder()
                    .setEpoch(snapshot.getEpoch())
                    .setRevision(snapshot.getRevision())
                    .setAnnounceVanishedDeaths(!snapshot.getState().isVanishedDeathsHidden())
                    .addAllFrozen(entriesOf(frozen, page))
                    .addAllStaff(entriesOf(staff, page));
            if (pageCount > 1) event.setPage(page).setPageCount(pageCount);
            pages.add(event.build());
        }
        return pages;
    }

    static ModerationStateEvent unpaged(ModerationStateEvent page) {
        return page.toBuilder().clearPage().clearPageCount().build();
    }

    private static int pagesFor(List<?> entries) {
        return (entries.size() + ModerationPages.PAGE_ENTRIES - 1) / ModerationPages.PAGE_ENTRIES;
    }

    private static <T> List<T> entriesOf(List<T> entries, int page) {
        int from = Math.min(entries.size(), page * ModerationPages.PAGE_ENTRIES);
        return entries.subList(from, Math.min(entries.size(), from + ModerationPages.PAGE_ENTRIES));
    }

    private static List<FrozenPlayer> frozen(ModerationState state) {
        List<FrozenPlayer> players = new ArrayList<>();
        for (Map.Entry<UUID, Freeze> frozen : state.getFrozen().entrySet()) {
            players.add(FrozenPlayer.newBuilder()
                    .setMinecraftUuid(frozen.getKey().toString())
                    .setStaffUuid(frozen.getValue().getStaff().toString())
                    .setFrozenAt(frozen.getValue().getFrozenAtMillis())
                    .build());
        }
        return players;
    }

    private static List<StaffSession> staff(ModerationState state) {
        List<StaffSession> sessions = new ArrayList<>();
        for (Map.Entry<UUID, StaffSessionState> staff : state.getStaff().entrySet()) {
            StaffSession.Builder session = StaffSession.newBuilder()
                    .setMinecraftUuid(staff.getKey().toString())
                    .setStaffMode(staff.getValue().isStaffMode())
                    .setVanished(staff.getValue().isVanished());
            UUID target = staff.getValue().getTarget();
            if (target != null) session.setTargetUuid(target.toString());
            sessions.add(session.build());
        }
        return sessions;
    }

    static ModerationSnapshot fromProto(ModerationStateEvent event) {
        Map<UUID, Freeze> frozen = new LinkedHashMap<>();
        for (FrozenPlayer player : event.getFrozenList()) {
            UUID target = Uuids.parse(player.getMinecraftUuid());
            UUID staff = Uuids.parse(player.getStaffUuid());
            if (target != null && staff != null) frozen.put(target, new Freeze(staff, player.getFrozenAt()));
        }
        Map<UUID, StaffSessionState> staff = new LinkedHashMap<>();
        for (StaffSession session : event.getStaffList()) {
            UUID member = Uuids.parse(session.getMinecraftUuid());
            if (member == null) continue;
            UUID target = session.hasTargetUuid() ? Uuids.parse(session.getTargetUuid()) : null;
            staff.put(member, new StaffSessionState(session.getStaffMode(), session.getVanished(), target));
        }
        return new ModerationSnapshot(event.getEpoch(), event.getRevision(),
                new ModerationState(frozen, staff, !event.getAnnounceVanishedDeaths()));
    }
}
