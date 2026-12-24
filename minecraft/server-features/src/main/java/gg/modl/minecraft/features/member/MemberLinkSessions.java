package gg.modl.minecraft.features.member;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.member.MemberSessionListener;
import gg.modl.minecraft.core.network.link.NetworkMemberLink;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

final class MemberLinkSessions implements MemberSessionListener {
    private final Consumer<BackendConnections> startReplayUploads;
    private final Runnable stopReplayUploads;
    private final PanelUrl panelUrl = PanelUrl.unresolved();
    private volatile @Nullable NetworkMemberLink link;

    MemberLinkSessions(Consumer<BackendConnections> startReplayUploads, Runnable stopReplayUploads) {
        this.startReplayUploads = startReplayUploads;
        this.stopReplayUploads = stopReplayUploads;
    }

    void use(NetworkMemberLink link) {
        this.link = link;
    }

    void shutdown() {
        NetworkMemberLink current = link;
        if (current != null) current.shutdown();
    }

    PanelUrl panelUrl() {
        return panelUrl;
    }

    @Override
    public void onConnected(MemberSession session) {
        panelUrl.update(session.getStartup().getPanelUrl());
        startReplayUploads.accept(session.getConnections());
        NetworkMemberLink current = link;
        if (current != null) current.connect(session);
    }

    @Override
    public void onRefreshed(StartupResponse startup) {
        panelUrl.update(startup.getPanelUrl());
    }

    @Override
    public void onDisconnected(MemberSession session) {
        stopReplayUploads.run();
        NetworkMemberLink current = link;
        if (current != null) current.disconnect();
    }

    @Override
    public void onDegraded(String reason) {
    }
}
