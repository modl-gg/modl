package gg.modl.minecraft.core.chat.verdict;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyVerdictMessageTest {
    private final UUID player = UUID.randomUUID();

    @Test
    void aCancelCarriesItsChannelAndText() throws IOException {
        Optional<ProxyVerdictMessage> denial = ProxyVerdictMessage.denialIn(player,
                payload(player.toString(), "COMMAND_RESULT", "CANCEL", "msg Steve"));

        assertTrue(denial.isPresent());
        assertEquals(ProxyVerdictChannel.COMMAND, denial.get().channel());
        assertEquals("msg Steve", denial.get().deniedText());
    }

    @Test
    void anOlderProxyWithoutTheTextStillDenies() throws IOException {
        Optional<ProxyVerdictMessage> denial = ProxyVerdictMessage.denialIn(player,
                payload(player.toString(), "CHAT_RESULT", "CANCEL", null));

        assertTrue(denial.isPresent());
        assertNull(denial.get().deniedText());
    }

    @Test
    void allowedModifiedAndMalformedPayloadsAreNoDenial() throws IOException {
        assertFalse(ProxyVerdictMessage.denialIn(player, payload(player.toString(), "CHAT_RESULT", "ALLOWED", null)).isPresent());
        assertFalse(ProxyVerdictMessage.denialIn(player, payload(player.toString(), "CHAT_RESULT", "MODIFY", "changed")).isPresent());
        assertFalse(ProxyVerdictMessage.denialIn(player, payload(player.toString(), "OTHER", "CANCEL", null)).isPresent());
        assertFalse(ProxyVerdictMessage.denialIn(player, new byte[] {1, 2}).isPresent());
    }

    @Test
    void aVerdictForAnotherPlayerIsIgnored() throws IOException {
        String otherPlayer = UUID.randomUUID().toString();

        assertFalse(ProxyVerdictMessage.denialIn(player, payload(otherPlayer, "CHAT_RESULT", "CANCEL", "hello")).isPresent());
    }

    @Test
    void aVerdictWhosePlayerIsNoUuidIsIgnored() throws IOException {
        assertFalse(ProxyVerdictMessage.denialIn(player, payload("not-a-uuid", "CHAT_RESULT", "CANCEL", "hello")).isPresent());
    }

    private static byte[] payload(String target, String queue, String result, String text) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeUTF(target);
        out.writeUTF(queue);
        out.writeUTF(result);
        if (text != null) out.writeUTF(text);
        return bytes.toByteArray();
    }
}
