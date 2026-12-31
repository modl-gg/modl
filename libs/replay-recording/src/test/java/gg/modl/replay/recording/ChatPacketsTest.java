package gg.modl.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatPacketsTest {
    private static final String CODE = "K7M2QX";

    private final TappedRecording tapped = new TappedRecording(ServerVersion.V_1_21_4);

    @Test
    void aLineWithTextThatIsKeptOutIsNotRecorded() throws Exception {
        tapped.chat().keepOut(CODE);

        assertEquals(List.of(), send(Component.text("Appeal code for ").append(Component.text(CODE))));

        List<String> recorded = send(Component.text("hello"));
        assertEquals(1, recorded.size());
        assertTrue(recorded.get(0).contains("hello"));
    }

    @Test
    void onlyTheNewestTextsAreKeptOut() throws Exception {
        tapped.chat().keepOut(CODE);
        for (int i = 0; i < ChatPackets.MOST_KEPT_OUT; i++) tapped.chat().keepOut("later-" + i + ".");

        assertEquals(1, send(Component.text(CODE)).size());
        assertEquals(List.of(), send(Component.text("later-0.")));
    }

    private List<String> send(Component text) throws Exception {
        tapped.send(PacketType.Play.Server.SYSTEM_CHAT_MESSAGE, new WrapperPlayServerSystemChatMessage(false, text));
        return tapped.newRecords();
    }
}
