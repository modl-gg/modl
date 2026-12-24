package gg.modl.minecraft.core.member;

import gg.modl.minecraft.api.http.response.StartupResponse;

public interface MemberSessionListener {
    void onConnected(MemberSession session);

    void onRefreshed(StartupResponse startup);

    void onDisconnected(MemberSession session);

    void onDegraded(String reason);
}
