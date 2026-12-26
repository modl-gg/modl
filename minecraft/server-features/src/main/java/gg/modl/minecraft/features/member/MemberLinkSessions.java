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
    private final Consumer<BackendConnections> startEvidenceUploads;
    private final Runnable stopEvidenceUploads;
    private final PanelUrl panelUrl = PanelUrl.unresolved();
    private volatile @Nullable NetworkMemberLink link;

    MemberLinkSessions(Consumer<BackendConnections> startEvidenceUploads, Runnable stopEvidenceUploads) {
        this.startEvidenceUploads = startEvidenceUploads;
        this.stopEvidenceUploads = stopEvidenceUploads;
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
        startEvidenceUploads.accept(session.getConnections());
        NetworkMemberLink current = link;
        if (current != null) current.connect(session);
    }

    @Override
    public void onRefreshed(StartupResponse startup) {
        panelUrl.update(startup.getPanelUrl());
    }

    @Override
    public void onDisconnected(MemberSession session) {
        stopEvidenceUploads.run();
        NetworkMemberLink current = link;
        if (current != null) current.disconnect();
    }

    @Override
    public void onDegraded(String reason) {
    }
}
