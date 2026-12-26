package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoicePacketDecryptor;
import org.jspecify.annotations.Nullable;
import su.plo.voice.api.addon.AddonInitializer;
import su.plo.voice.api.addon.AddonLoaderScope;
import su.plo.voice.api.addon.InjectPlasmoVoice;
import su.plo.voice.api.addon.annotation.Addon;
import su.plo.voice.api.encryption.Encryption;
import su.plo.voice.api.encryption.EncryptionException;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.player.VoiceServerPlayer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.function.LongSupplier;

@Addon(id = PlasmoServerAddon.ID, name = "modl", scope = AddonLoaderScope.SERVER, version = "3", authors = {"modl"})
public final class PlasmoServerAddon implements AddonInitializer {
    public static final String ID = "pv-addon-modl";
    static final String ENCRYPTION_UNAVAILABLE = "Plasmo Voice encryption is unavailable; voice evidence is off on this server.";

    @InjectPlasmoVoice
    private @Nullable PlasmoVoiceServer voiceServer;

    private final VoiceHost host;
    private final LongSupplier clock;
    private volatile @Nullable Runnable stopListening;
    private volatile boolean decrypting;

    PlasmoServerAddon(VoiceHost host, LongSupplier clock) {
        this.host = host;
        this.clock = clock;
    }

    @Override
    public void onAddonInitialize() {
        PlasmoVoiceServer server = voiceServer;
        if (server == null) return;
        PlasmoMuteListener listener = new PlasmoMuteListener(host, clock);
        server.getEventBus().register(this, listener);
        server.getEventBus().register(this, new PlasmoAudienceListener(host, clock, () -> onlineVoicePlayers(server)));
        listener.adoptSessions(onlineVoicePlayers(server));
        decrypting = useEncryption(server);
        stopListening = host.roster().listen((player, muted) -> host.players().runForPlayer(player, () -> refresh(server, player)));
    }

    @Override
    public void onAddonShutdown() {
        Runnable stop = stopListening;
        stopListening = null;
        if (stop != null) stop.run();
        if (decrypting) host.decryptPacketsWith(null);
        decrypting = false;
        PlasmoVoiceServer server = voiceServer;
        if (server != null) server.getEventBus().unregister(this);
    }

    boolean initialized() {
        return stopListening != null;
    }

    boolean decrypting() {
        return decrypting;
    }

    private boolean useEncryption(PlasmoVoiceServer server) {
        Encryption encryption = server.getDefaultEncryption();
        if (encryption == null) {
            host.decryptPacketsWith(null);
            host.logger().warning(ENCRYPTION_UNAVAILABLE);
            return false;
        }
        host.decryptPacketsWith(decryptorOf(encryption));
        return true;
    }

    static VoicePacketDecryptor decryptorOf(Encryption encryption) {
        return (data, offset, length) -> {
            try {
                return encryption.decrypt(Arrays.copyOfRange(data, offset, offset + length));
            } catch (EncryptionException failure) {
                throw new IOException("Plasmo Voice could not decrypt a voice packet", failure);
            }
        };
    }

    private static Collection<VoiceServerPlayer> onlineVoicePlayers(PlasmoVoiceServer server) {
        Collection<VoiceServerPlayer> players = server.getPlayerManager().getPlayers();
        return players == null ? Collections.<VoiceServerPlayer>emptyList() : new ArrayList<>(players);
    }

    private static void refresh(PlasmoVoiceServer server, UUID player) {
        server.getPlayerManager().getPlayerById(player).ifPresent(online -> server.getTcpPacketManager().broadcastPlayerInfoUpdate(online));
    }
}
