package gg.modl.backend.livemoderation.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.livemoderation.watch.WatchService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.voice.settings.LiveVoiceActivity;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PanelLiveWatchControllerTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theWatchListSaysWhetherLiveVoiceIsActive(boolean active) {
        WatchService watchService = mock(WatchService.class);
        when(watchService.list()).thenReturn(List.of());
        LiveVoiceActivity liveVoice = () -> active;

        var response = new PanelLiveWatchController(watchService, mock(IssuerNameResolver.class), liveVoice).list();

        assertEquals(active, response.getVoiceActive());
    }
}
