package gg.modl.minecraft.features.member;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.VersionMismatchReports;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.core.voice.LocaleVoiceTexts;
import gg.modl.update.plugin.PluginServerRole;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MemberLinkSessionsTest {
    private static final String UNLINKED = "voice.processing_notice_unlinked";

    private final LocaleManager locale = new LocaleManager();
    private final MemberLinkSessions sessions = new MemberLinkSessions(connections -> { }, () -> { });
    private final LocaleVoiceTexts texts = new LocaleVoiceTexts(() -> locale, sessions.panelUrl()::known);

    @Test
    void aMemberWhoseStartupNamesNoPanelUrlShowsTheUnlinkedProcessingNotice() {
        sessions.onConnected(session(""));

        assertEquals(locale.text(UNLINKED), texts.processingNotice());
    }

    @Test
    void aMemberWhoseStartupNamesAnInvalidPanelUrlShowsTheUnlinkedProcessingNotice() {
        sessions.onConnected(session("not a panel url"));

        assertEquals(locale.text(UNLINKED), texts.processingNotice());
    }

    @Test
    void aMemberLinksTheNormalizedPanelUrlAndKeepsItWhenALaterStartupNamesAnInvalidOne() {
        sessions.onConnected(session("HTTPS://Panel.Example.test/"));
        sessions.onConnected(session(""));

        assertEquals("https://panel.example.test/privacy/moderation", linkOf(texts.processingNotice()));
    }

    @Test
    void aMemberLinksAChangedPanelUrlWithoutANewSession() {
        sessions.onConnected(session("https://old.example.test"));

        sessions.onRefreshed(startup("https://new.example.test"));

        assertEquals("https://new.example.test/privacy/moderation", linkOf(texts.processingNotice()));
    }

    private static String linkOf(ChatText notice) {
        return notice.runs().stream()
                .map(TextRun::click)
                .filter(Objects::nonNull)
                .map(TextClick::value)
                .findFirst()
                .orElse("");
    }

    private static MemberSession session(String panelUrl) {
        BackendConnections connections = new BackendConnections(BackendEndpoint.of("http://127.0.0.1:8080", "modl_key"),
                BackendClientIdentity.newBoot(PlatformType.SPIGOT, PluginServerRole.MEMBER), new VersionMismatchReports(), SelfUpdate.NONE);
        return MemberSession.of(connections, startup(panelUrl), unusedClient());
    }

    private static StartupResponse startup(String panelUrl) {
        return new StartupResponse(panelUrl, null, "srv-member", false, 1, Collections.<String>emptyList());
    }

    private static ModlHttpClient unusedClient() {
        return (ModlHttpClient) Proxy.newProxyInstance(ModlHttpClient.class.getClassLoader(),
                new Class<?>[] {ModlHttpClient.class}, (proxy, method, arguments) -> {
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
