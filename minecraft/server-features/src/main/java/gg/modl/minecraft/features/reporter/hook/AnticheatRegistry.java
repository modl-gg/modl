package gg.modl.minecraft.features.reporter.hook;

import gg.modl.minecraft.api.anticheat.ModlAnticheats;
import gg.modl.minecraft.api.anticheat.RegisteredAnticheat;
import gg.modl.minecraft.core.feature.ServerFeatureFacts;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class AnticheatRegistry {
    private final List<AnticheatIntegration> integrations;
    private final PluginLogger logger;
    private final Map<String, AnticheatAttachment> attached = new LinkedHashMap<>();
    private final Set<String> failed = new HashSet<>();
    private final ConcurrentMap<String, External> external = new ConcurrentHashMap<>();
    private final ModlAnticheats api = this::register;
    private List<String> reportedDetected = Collections.emptyList();
    private volatile @Nullable AnticheatFlagSink sink;
    private volatile Runnable changed = AnticheatRegistry::nobodyListens;

    public AnticheatRegistry(List<AnticheatIntegration> integrations, PluginLogger logger) {
        this.integrations = Collections.unmodifiableList(new ArrayList<>(integrations));
        this.logger = logger;
    }

    public ModlAnticheats api() {
        return api;
    }

    public void listen(@Nullable Runnable listener) {
        changed = listener == null ? AnticheatRegistry::nobodyListens : listener;
    }

    private static void nobodyListens() {
    }

    public void enable(AnticheatFlagSink next) {
        detachAll();
        sink = next;
        attachInstalled(next);
    }

    public void disable() {
        sink = null;
        detachAll();
    }

    public void refresh() {
        boolean updated = detachUninstalled();
        AnticheatFlagSink current = sink;
        if (current != null) updated |= attachInstalled(current);
        List<String> now = detected();
        updated |= !now.equals(reportedDetected);
        reportedDetected = now;
        if (updated) changed.run();
    }

    public boolean active() {
        return sink != null && (!attached.isEmpty() || !external.isEmpty());
    }

    public List<String> detected() {
        List<String> names = new ArrayList<>();
        for (AnticheatIntegration integration : integrations) {
            if (installed(integration)) names.add(integration.name());
        }
        for (External registered : external.values()) names.add(registered.source.name());
        return names;
    }

    private RegisteredAnticheat register(String anticheatName) {
        String name = Objects.requireNonNull(anticheatName, "anticheatName").trim();
        if (!validName(name)) {
            throw new IllegalArgumentException("an anticheat name has 1 to " + ServerFeatureFacts.MAX_NAME_LENGTH
                    + " printable characters");
        }
        DetectionSource source = DetectionSource.named(name);
        if (builtInNamed(source.key())) throw new IllegalArgumentException(name + " is built into modl");
        External registered = new External(source);
        external.put(source.key(), registered);
        logger.info("Hooked into " + name);
        changed.run();
        return registered;
    }

    private static boolean validName(String name) {
        if (name.isEmpty() || name.length() > ServerFeatureFacts.MAX_NAME_LENGTH) return false;
        for (int index = 0; index < name.length(); index++) {
            if (Character.isISOControl(name.charAt(index))) return false;
        }
        return true;
    }

    private boolean builtInNamed(String key) {
        for (AnticheatIntegration integration : integrations) {
            if (DetectionSource.keyOf(integration.name()).equals(key)) return true;
        }
        return false;
    }

    private boolean attachInstalled(AnticheatFlagSink current) {
        boolean updated = false;
        for (AnticheatIntegration integration : integrations) updated |= attachIfInstalled(integration, current);
        return updated;
    }

    private boolean attachIfInstalled(AnticheatIntegration integration, AnticheatFlagSink current) {
        String key = DetectionSource.keyOf(integration.name());
        if (attached.containsKey(key) || failed.contains(key) || !installed(integration)) return false;
        try {
            AnticheatAttachment attachment = integration.attach(current);
            if (attachment == null) return false;
            attached.put(key, attachment);
            logger.info("Hooked into " + integration.name());
            return true;
        } catch (RuntimeException | LinkageError e) {
            failed.add(key);
            logger.warning("Failed to hook into " + integration.name() + ": " + e.getMessage());
            return false;
        }
    }

    private boolean detachUninstalled() {
        boolean updated = false;
        for (AnticheatIntegration integration : integrations) {
            String key = DetectionSource.keyOf(integration.name());
            AnticheatAttachment attachment = attached.get(key);
            if (attachment == null || installed(integration)) continue;
            attached.remove(key);
            detach(integration.name(), attachment);
            updated = true;
        }
        return updated;
    }

    private void detachAll() {
        for (AnticheatIntegration integration : integrations) {
            AnticheatAttachment attachment = attached.remove(DetectionSource.keyOf(integration.name()));
            if (attachment != null) detach(integration.name(), attachment);
        }
        failed.clear();
    }

    private void detach(String name, AnticheatAttachment attachment) {
        try {
            attachment.detach();
        } catch (RuntimeException | LinkageError e) {
            logger.warning("Failed to unhook " + name + ": " + e.getMessage());
        }
    }

    private static boolean installed(AnticheatIntegration integration) {
        try {
            return integration.installed();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private final class External implements RegisteredAnticheat {
        private final DetectionSource source;

        private External(DetectionSource source) {
            this.source = source;
        }

        @Override
        public String name() {
            return source.name();
        }

        @Override
        public void flag(UUID player, String playerName, String check, String details) {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(playerName, "playerName");
            Objects.requireNonNull(check, "check");
            AnticheatFlagSink current = sink;
            if (current == null || external.get(source.key()) != this) return;
            current.flag(source, player, playerName, check, details == null ? "" : details);
        }

        @Override
        public void unregister() {
            if (external.remove(source.key(), this)) changed.run();
        }
    }
}
